//! Job
//!
//! A Job is a complete unit of work.
//! A Task is a sub-unit: many tasks are composed together to form a single job.

pub mod store;

pub use self::store::{JobStore, JobStoreRef};
use crate::clock::{Clock, Scheduler, SchedulerRef};
use crate::core::{Duration, Instant, Listing};
use crate::job::store::NextTimer;
use crate::opentelemetry::{DynTracer, TraceParent};
use crate::pg_num::PgU16;
use crate::types::{DisplayErrorChain, WeakError};
use crate::user::{ShortUser, UserIdRef};
use core::fmt;
use core::pin::{Pin, pin};
use dashmap::DashMap;
use dashmap::mapref::entry::Entry;
use futures::future::select;
use opentelemetry::KeyValue;
use opentelemetry::trace::{FutureExt, Status, TraceContextExt, TraceId, Tracer};
use opentelemetry::trace::{Span, SpanKind};
#[cfg(feature = "serde")]
use serde::{Deserialize, Serialize};
use std::any::{Any, TypeId};
use std::borrow::Cow;
use std::collections::{HashMap, HashSet};
use std::convert::Infallible;
use std::future::Future;
use std::marker::PhantomData;
use std::sync::Arc;
use std::sync::atomic::AtomicU16;
use thiserror::Error;
use tokio::sync::Notify;
use tokio::sync::broadcast;

declare_new_uuid! {
  pub struct JobId(Uuid);
  pub type ParseError = JobIdParseError;
  const SQL_NAME = "job_id";
}

declare_new_string! {
  pub struct TaskKind(String);
  pub type ParseError = TaskKindParseError;
  const PATTERN = r"^[A-Z][A-Za-z0-9]{0,31}$";
  const SQL_NAME = "task_kind";
}

#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct StoredJob {
  pub id: JobId,
  pub created_at: Instant,
  pub root_task: TaskId,
}

declare_new_uuid! {
  pub struct TaskId(Uuid);
  pub type ParseError = TaskIdParseError;
  const SQL_NAME = "task_id";
}

#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TaskRevId {
  pub id: TaskId,
  pub rev: u32,
}

#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Clone, Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct ShortStoredTask {
  pub id: TaskId,
  pub job_id: JobId,
  pub parent: Option<TaskId>,
  pub status: TaskStatus,
  pub status_message: Option<String>,
  pub created_at: Instant,
  pub advanced_at: Instant,
  pub step_count: u32,
  pub running_time: Duration,
}

#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Clone, Debug)]
pub struct StoredTask<Opaque> {
  #[cfg_attr(feature = "serde", serde(flatten))]
  pub short: ShortStoredTask,
  pub state: StoredTaskState<Opaque>,
}

#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Clone, Debug)]
pub struct StoredTaskState<Opaque> {
  pub kind: Cow<'static, str>,
  pub data_version: u32,
  pub options: Opaque,
  pub state: Opaque,
}

#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Clone, Debug)]
pub struct UpdateTaskOptions<'a, Opaque> {
  pub id: TaskId,
  pub current_step: u32,
  pub step_time: Duration,
  pub status: TaskStatus,
  pub status_message: Option<&'a str>,
  pub state: Opaque,
}

#[derive(Debug, Clone)]
pub struct AnyBox {
  inner: Arc<dyn Any + Send + Sync>,
}

impl AnyBox {
  pub fn new<T: Any + Send + Sync>(v: T) -> Self {
    Self { inner: Arc::new(v) }
  }
}

pub trait WriteOpaque<Opaque> {
  type WriteError: std::error::Error;

  fn write_opaque(&self) -> Result<Opaque, Self::WriteError>;
}

impl<T> WriteOpaque<AnyBox> for T
where
  T: Any + Send + Sync + Clone,
{
  type WriteError = Infallible;

  fn write_opaque(&self) -> Result<AnyBox, Self::WriteError> {
    Ok(AnyBox {
      inner: Arc::new(self.clone()),
    })
  }
}

#[cfg(feature = "serde")]
impl<T> WriteOpaque<serde_json::Value> for T
where
  T: Serialize + Clone,
{
  type WriteError = serde_json::Error;

  fn write_opaque(&self) -> Result<serde_json::Value, Self::WriteError> {
    serde_json::to_value(self.clone())
  }
}

pub trait ReadOpaque<Opaque> {
  type ReadError: std::error::Error;

  fn read_opaque(opaque: &Opaque) -> Result<Self, Self::ReadError>
  where
    Self: Sized;
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
#[error(
  "failed to read `AnyBox` of {expected_type_name:?}: expected `TypeId` = {expected_type_id:?}, actual `TypeId` = {actual_type_id:?}"
)]
pub struct ReadAnyBoxError {
  expected_type_name: &'static str,
  expected_type_id: TypeId,
  actual_type_id: TypeId,
}

impl<T> ReadOpaque<AnyBox> for T
where
  T: Any + Clone,
{
  type ReadError = ReadAnyBoxError;

  fn read_opaque(opaque: &AnyBox) -> Result<T, Self::ReadError> {
    match opaque.inner.downcast_ref::<T>() {
      Some(r) => Ok(r.clone()),
      None => {
        let expected_type_name: &'static str = core::any::type_name::<T>();
        let expected_type_id = TypeId::of::<T>();
        let actual_type_id = opaque.inner.type_id();
        Err(ReadAnyBoxError {
          expected_type_name,
          expected_type_id,
          actual_type_id,
        })
      }
    }
  }
}

#[cfg(feature = "serde")]
impl<T> ReadOpaque<serde_json::Value> for T
where
  T: for<'de> Deserialize<'de>,
{
  type ReadError = serde_json::Error;

  fn read_opaque(opaque: &serde_json::Value) -> Result<T, Self::ReadError> {
    serde_json::from_value(opaque.clone())
  }
}

// pub struct JobCx<'rt, TyClock> {
//   id: TaskId,
//   rt: &'rt JobRuntime<TyClock>,
// }

// #[async_trait]
// pub trait SchedulerJobCx: Send + Sync {
//   async fn poll_handle<T: ReadOpaque<AnyBox>>(&self, handle: &TaskHandle<T>) -> TaskPoll<T>;
//
//   async fn sleep(&self, duration: Duration) -> TaskHandle<()>;
// }
//
// #[async_trait]
// impl<'rt, TyClock> SchedulerJobCx for JobCx<'rt, TyClock>
// where
//   TyClock: Scheduler,
// {
//   async fn poll_handle<T: ReadOpaque<AnyBox>>(&self, handle: &TaskHandle<T>) -> TaskPoll<T> {
//     self.rt.poll_handle(handle).await
//   }
//
//   async fn sleep(&self, duration: Duration) -> TaskHandle<()> {
//     self.rt.sleep(self.id, duration).await
//   }
// }

// pub trait Task<Arg> {
//   const NAME: &'static str;
//   type Output;
//
//   #[must_use]
//   fn call_mut<'afn, 'fut>(&'afn mut self, arg: Arg) -> Pin<Box<dyn Future<Output = Self::Output> + Send + 'fut>>
//     where
//       'afn: 'fut,
//       Arg: 'fut,
//       Self: 'fut;
// }

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum TaskPoll<T> {
  Ready(T),
  Pending,
}

impl<T> TaskPoll<T> {
  pub fn map<U, F>(self, f: F) -> TaskPoll<U>
  where
    F: FnOnce(T) -> U,
  {
    match self {
      Self::Ready(t) => TaskPoll::Ready(f(t)),
      Self::Pending => TaskPoll::Pending,
    }
  }
}

impl<T, O> WriteOpaque<TaskPoll<O>> for TaskPoll<T>
where
  T: WriteOpaque<O>,
{
  type WriteError = T::WriteError;

  fn write_opaque(&self) -> Result<TaskPoll<O>, Self::WriteError> {
    match self {
      Self::Ready(value) => value.write_opaque().map(TaskPoll::Ready),
      Self::Pending => Ok(TaskPoll::Pending),
    }
  }
}

pub trait Task<Arg> {
  const NAME: &'static str;
  const VERSION: u32;
  type Output;

  #[must_use]
  fn poll<'afn, 'fut>(&'afn mut self, arg: Arg) -> Pin<Box<dyn Future<Output = TaskPoll<Self::Output>> + Send + 'fut>>
  where
    'afn: 'fut,
    Arg: 'fut,
    Self: 'fut;
}

impl<TH, Arg> AsyncFnMut<Arg> for TH
where
  TH: Task<Arg>,
{
  type Output = TaskPoll<TH::Output>;

  fn call_mut<'afn, 'fut>(&'afn mut self, arg: Arg) -> Pin<Box<dyn Future<Output = Self::Output> + Send + 'fut>>
  where
    'afn: 'fut,
    Arg: 'fut,
    Self: 'fut,
  {
    self.poll(arg)
  }
}

pub trait AsyncFnMut<Arg> {
  type Output;

  #[must_use]
  fn call_mut<'afn, 'fut>(&'afn mut self, arg: Arg) -> Pin<Box<dyn Future<Output = Self::Output> + Send + 'fut>>
  where
    'afn: 'fut,
    Arg: 'fut,
    Self: 'fut;
}

pub trait AsyncFn2<Arg0, Arg1> {
  type Output;

  #[must_use]
  fn call2<'afn, 'fut>(&'afn self, arg0: Arg0, arg1: Arg1) -> Pin<Box<dyn Future<Output = Self::Output> + Send + 'fut>>
  where
    'afn: 'fut,
    Arg0: 'fut,
    Arg1: 'fut,
    Self: 'fut;
}

#[derive(Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Default)]
pub struct OpaqueAsyncFnMutCaller<F, OpaqueOut> {
  phantom: PhantomData<fn(F) -> OpaqueOut>,
}

impl<F, OpaqueOut> fmt::Debug for OpaqueAsyncFnMutCaller<F, OpaqueOut> {
  fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
    f.debug_struct("OpaqueAsyncFnMutCaller")
      .field(
        "phantom",
        &format!(
          "PhantomData<fn({}) -> {}>",
          core::any::type_name::<F>(),
          core::any::type_name::<OpaqueOut>()
        ),
      )
      .finish()
  }
}

impl<F, OpaqueOut> OpaqueAsyncFnMutCaller<F, OpaqueOut> {
  pub fn new() -> Self {
    Self { phantom: PhantomData }
  }
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash, Error)]
pub enum OpaqueAsyncFnMutCallError {
  #[error("failed to read opaque function")]
  ReadFn(#[source] WeakError),
  #[error("failed to write opaque function")]
  WriteFn(#[source] WeakError),
  #[error("failed to write opaque output")]
  WriteOut(#[source] WeakError),
}

impl OpaqueAsyncFnMutCallError {
  pub fn read_fn<E: std::error::Error>(e: E) -> Self {
    Self::ReadFn(WeakError::wrap(e))
  }
  pub fn write_fn<E: std::error::Error>(e: E) -> Self {
    Self::WriteFn(WeakError::wrap(e))
  }
  pub fn write_out<E: std::error::Error>(e: E) -> Self {
    Self::WriteOut(WeakError::wrap(e))
  }
}

impl<'of, F, OpaqueF, Arg, OpaqueOut> AsyncFn2<&'of mut OpaqueF, Arg> for OpaqueAsyncFnMutCaller<F, OpaqueOut>
where
  F: AsyncFnMut<Arg> + ReadOpaque<OpaqueF> + WriteOpaque<OpaqueF> + Send,
  F::Output: WriteOpaque<OpaqueOut>,
  OpaqueF: Send,
  Arg: Send,
{
  type Output = Result<OpaqueOut, OpaqueAsyncFnMutCallError>;

  fn call2<'afn, 'fut>(
    &'afn self,
    opaque_afn: &'of mut OpaqueF,
    arg: Arg,
  ) -> Pin<Box<dyn Future<Output = Self::Output> + Send + 'fut>>
  where
    'afn: 'fut,
    &'of OpaqueF: 'fut,
    Arg: 'fut,
    Self: 'fut,
  {
    Box::pin(async move {
      let mut afn: F = F::read_opaque(&*opaque_afn).map_err(OpaqueAsyncFnMutCallError::read_fn)?;
      let out = afn.call_mut(arg).await;
      *opaque_afn = afn.write_opaque().map_err(OpaqueAsyncFnMutCallError::write_fn)?;
      out.write_opaque().map_err(OpaqueAsyncFnMutCallError::write_out)
    })
  }
}

declare_new_enum! {
  pub enum TaskStatus {
    #[str("Complete")]
    Complete,
    #[str("Available")]
    Available,
    #[str("Blocked")]
    Blocked,
  }
  pub type ParseError = TaskStatusParseError;
  const SQL_NAME = "task_status";
}

impl TaskStatus {
  pub fn can_transition_to(self, other: Self) -> bool {
    use TaskStatus::*;
    match self {
      Available | Blocked => true,
      Complete => matches!(other, Complete),
    }
  }
}

declare_new_int! {
  /// The [`TickSalt`] is an opaque value to distinguish two consecutive ticks that occurred during the same `Instant`.
  ///
  /// The only guarantee is that any consecutive pair of ticks occurring during the same instant will get a different
  /// value. In particular, a higher value does not mean that the tick occurred later. A valid usage would be to just
  /// alternate between two values.
  pub struct TickSalt(u16);
  pub type RangeError = TickSaltRangeError;
  const BOUNDS = 0..=65535;
  type SqlType = PgU16;
  const SQL_NAME = "tick_salt";
}

// This deliberately implements a partial order, but maybe it's OK to use total ordering?
#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub struct Tick {
  pub time: Instant,
  pub salt: TickSalt,
}

impl PartialOrd for Tick {
  fn partial_cmp(&self, other: &Self) -> Option<core::cmp::Ordering> {
    use core::cmp::Ordering::*;
    match Ord::cmp(&self.time, &other.time) {
      Equal => None,
      ordering @ (Greater | Less) => Some(ordering),
    }
  }
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash)]
#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
pub struct Job {
  pub id: JobId,
  pub created_at: Instant,
  pub created_by: Option<ShortUser>,
  pub task: ShortTask,
}

#[derive(Debug, Clone)]
#[cfg_attr(feature = "serde", derive(PartialEq, Eq, Serialize, Deserialize))]
pub struct ApiTask {
  pub id: TaskId,
  pub revision: u32,
  pub polled_at: Option<Instant>,
  pub status: TaskStatus,
  pub starvation: i32,
  pub kind: TaskKind,
  pub kind_version: u32,
  pub state: OpaqueTask,
  pub output: Option<OpaqueValue>,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Ord, Hash)]
#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
pub struct ShortTask {
  pub id: TaskId,
  pub revision: u32,
  pub polled_at: Option<Instant>,
  pub status: TaskStatus,
  pub starvation: i32,
  pub kind: TaskKind,
  pub kind_version: u32,
}

#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct StoreTask<OpaqueTask, OpaqueValue = OpaqueTask> {
  /// Id for this task
  pub id: TaskId,
  /// Reference to overall job containing this task.
  pub job: ShortStoreJob,
  /// Revision for task, increment on every update
  pub revision: u32,
  /// Handler name / Task type
  pub kind: TaskKind,
  /// Handler version / version of the state
  pub kind_version: u32,
  /// Time when the task was created.
  ///
  /// It may not have been polled ever.
  pub created_at: Instant,
  /// Last time when task polling completed.
  pub polled_at: Option<Tick>,
  /// Task status
  pub status: TaskStatus,
  /// How strongly a task asked to be prioritized
  pub starvation: i32,
  /// Serialized state
  pub state: OpaqueTask,
  /// Serialized value (if complete)
  pub output: Option<OpaqueValue>,
}

impl<OpaqueTask, OpaqueValue> StoreTask<OpaqueTask, OpaqueValue> {
  pub const fn rev_id(&self) -> TaskRevId {
    TaskRevId {
      id: self.id,
      rev: self.revision,
    }
  }

  pub fn to_short(&self) -> ShortStoreTask {
    ShortStoreTask {
      id: self.id,
      revision: self.revision,
      kind: self.kind.clone(),
      kind_version: self.kind_version,
      created_at: self.created_at,
      polled_at: self.polled_at,
      status: self.status,
      starvation: self.starvation,
    }
  }
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Hash)]
pub struct ShortStoreTask {
  /// Id for this task
  pub id: TaskId,
  /// Revision for task, increment on every update
  pub revision: u32,
  /// Handler name / Task type
  pub kind: TaskKind,
  /// Handler version / version of the state
  pub kind_version: u32,
  /// Time when the task was created.
  ///
  /// It may not have been polled ever.
  pub created_at: Instant,
  /// Last time when task polling completed.
  pub polled_at: Option<Tick>,
  /// Task status
  pub status: TaskStatus,
  /// How often the task itself asked to be prioritized
  pub starvation: i32,
}

#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Hash)]
pub struct StoreJob {
  pub id: JobId,
  pub created_at: Instant,
  pub created_by: Option<UserIdRef>,
  pub producer_span: Option<TraceParent>,
  pub task: ShortStoreTask,
}

/// Like `StoreJob`, but without `task`
#[derive(Debug, Clone, PartialEq, Eq, PartialOrd, Hash)]
pub struct ShortStoreJob {
  pub id: JobId,
  pub created_at: Instant,
  pub created_by: Option<UserIdRef>,
  pub producer_span: Option<TraceParent>,
}

#[cfg(feature = "serde")]
pub type OpaqueTask = serde_json::Value;
#[cfg(not(feature = "serde"))]
pub type OpaqueTask = AnyBox;
#[cfg(feature = "serde")]
pub type OpaqueValue = serde_json::Value;
#[cfg(not(feature = "serde"))]
pub type OpaqueValue = AnyBox;

#[derive(Debug, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TaskHandle<T> {
  id: TaskId,
  phantom: PhantomData<fn() -> T>,
}

impl<T> Clone for TaskHandle<T> {
  fn clone(&self) -> Self {
    *self
  }
}

impl<T> Copy for TaskHandle<T> {}

impl<T> TaskHandle<T> {
  fn new(id: TaskId) -> Self {
    Self {
      id,
      phantom: PhantomData,
    }
  }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TimerHandle {
  deadline: Instant,
}

/// A resource that a task can wait on
#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub enum TaskBlock {
  Deadline(Instant),
  Task(TaskId),
}

pub enum TaskEvent {
  DeadlineReady(Instant),
  TaskComplete(TaskId, OpaqueValue),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
#[cfg_attr(feature = "serde", derive(Serialize, Deserialize))]
pub struct Sleep {
  deadline: Instant,
}

impl Sleep {
  pub const fn until(deadline: Instant) -> Self {
    Self { deadline }
  }
}

impl<'cx, Cx> Task<&'cx mut Cx> for Sleep
where
  Cx: TaskCx,
{
  const NAME: &'static str = "Sleep";
  const VERSION: u32 = 1;
  type Output = ();

  fn poll<'afn, 'fut>(
    &'afn mut self,
    cx: &'cx mut Cx,
  ) -> Pin<Box<dyn Future<Output = TaskPoll<Self::Output>> + Send + 'fut>>
  where
    'afn: 'fut,
    &'cx mut Cx: 'fut,
    Self: 'fut,
  {
    Box::pin(async move {
      if cx.now() >= self.deadline {
        TaskPoll::Ready(())
      } else {
        cx.register_timer(self.deadline);
        TaskPoll::Pending
      }
    })
  }
}

#[derive(Debug, Clone, PartialEq, Eq, Hash, Error)]
pub enum TickError {
  #[error("failed to update job store timers")]
  UpdateTimers(#[from] store::OnTimerError),
  #[error("failed to retrieve tasks with query {1:?}")]
  GetTasks(#[source] store::GetTasksError, store::GetTasks),
  #[error("no handler registered for task {0:?}")]
  MissingHandler(ShortStoreTask),
  #[error("failed to call task {1:?}")]
  CallTask(#[source] OpaqueAsyncFnMutCallError, TaskId),
  #[error("failed to update store value for task {1:?}")]
  UpdateTask(#[source] store::UpdateTaskError, TaskId),
  #[error("failed to create timer for task {1:?} and deadline {2:?}")]
  CreateTimer(#[source] store::CreateTimerError, TaskId, Instant),
  #[error("reached max iteration while draining ready tasks")]
  Stuck,
}

pub type DynJobRuntime<'reg, TyExtra> = JobRuntime<
  'reg,
  Arc<dyn Scheduler<Timer = Pin<Box<dyn Future<Output = ()> + Send>>>>,
  Arc<dyn JobStore<OpaqueTask, OpaqueValue>>,
  DynTracer,
  TyExtra,
>;

pub struct JobRuntime<'reg, TyClock, TyJobStore, TyTracer, TyExtra> {
  pub clock: TyClock,
  job_store: TyJobStore,
  extra: TyExtra,
  #[allow(clippy::type_complexity)] // No good way to split this type
  registry: HashMap<
    &'static str,
    Box<
      dyn 'reg
        + for<'cx> AsyncFn2<
          &'cx mut OpaqueTask,
          &'cx mut JobContext<'cx, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>,
          Output = Result<TaskPoll<OpaqueValue>, OpaqueAsyncFnMutCallError>,
        >
        + Send
        + Sync,
    >,
  >,
  tick_salt: AtomicU16,
  tracer: TyTracer,
  job_created: Notify,
  /// Map from task ids to sender channels
  ///
  /// This is used by the task runner to notify task completion to `.join` callers.
  join_channels: DashMap<TaskId, broadcast::Sender<OpaqueValue>>,
}

impl<TyClock, TyJobStore, TyTracer, TyExtra> JobRuntime<'_, TyClock, TyJobStore, TyTracer, TyExtra> {
  pub fn new(clock: TyClock, job_store: TyJobStore, tracer: TyTracer, extra: TyExtra) -> Self {
    Self {
      clock,
      job_store,
      extra,
      registry: HashMap::new(),
      tick_salt: AtomicU16::new(0),
      tracer,
      job_created: Notify::new(),
      join_channels: DashMap::new(),
    }
  }
}

impl<'reg, TyClock, TyJobStore, TyTracer, TyExtra> JobRuntime<'reg, TyClock, TyJobStore, TyTracer, TyExtra> {
  pub fn register<Handler>(&mut self)
  where
    for<'cx> Handler: 'reg
      + Task<&'cx mut JobContext<'cx, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>>
      + ReadOpaque<OpaqueTask>
      + WriteOpaque<OpaqueTask>
      + Send,
    for<'cx> <Handler as Task<&'cx mut JobContext<'cx, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>>>::Output:
      WriteOpaque<OpaqueValue>,
    TyClock: Sync,
    TyJobStore: Sync,
    TyTracer: Sync,
    TyExtra: Sync,
  {
    let caller = Box::new(OpaqueAsyncFnMutCaller::<Handler, TaskPoll<OpaqueValue>>::new());
    let old = self.registry.insert(Handler::NAME, caller);
    if old.is_some() {
      panic!("duplicate task register for name {:?}", Handler::NAME);
    }
  }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TickSummary {
  complete: u32,
  available: u32,
  blocked: u32,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct TickOneSummary {
  status: TaskStatus,
}

impl<'reg, TyClock, TyJobStore, TyTracer, TyExtra> JobRuntime<'reg, TyClock, TyJobStore, TyTracer, TyExtra>
where
  TyClock: SchedulerRef,
  TyJobStore: JobStoreRef<OpaqueTask, OpaqueValue>,
  TyTracer: Tracer,
  TyTracer::Span: Send + Sync + 'static,
{
  pub async fn spawn<Handler>(
    &self,
    task: Handler,
    user: Option<UserIdRef>,
  ) -> Result<
    (
      StoreJob,
      TaskHandle<<Handler as Task<&mut JobContext<'_, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>>>::Output>,
    ),
    WeakError,
  >
  where
    for<'cx> Handler: 'reg
      + Task<&'cx mut JobContext<'cx, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>>
      + WriteOpaque<OpaqueTask>
      + Send
      + Sync,
  {
    let clock = self.clock.clock();
    let now = clock.now();
    let span = self.tracer.build(
      self
        .tracer
        .span_builder("JobRuntime::spawn")
        .with_kind(SpanKind::Producer)
        .with_attributes([
          KeyValue::new("task.kind", Handler::NAME),
          KeyValue::new("task.kind_version", i64::from(Handler::VERSION)),
        ])
        .with_start_time(now.into_system()),
    );
    let producer_span = TraceParent::from_span_context(span.span_context());
    let producer_span = if producer_span.trace_id == TraceId::INVALID {
      None
    } else {
      Some(producer_span)
    };
    let ocx = opentelemetry::Context::current_with_span(span);
    let res = self
      .spawn_inner(task, user, producer_span)
      .with_context(ocx.clone())
      .await;
    let span = ocx.span();
    span.set_status(match res.as_ref() {
      Ok(v) => {
        let (job, _handle) = &v;
        span.set_attribute(KeyValue::new("job.id", job.id.to_string()));
        span.set_attribute(KeyValue::new("task.id", job.task.id.to_string()));
        Status::Ok
      }
      Err(e) => Status::Error {
        description: Cow::Owned(format!("{}", DisplayErrorChain(e))),
      },
    });
    span.end_with_timestamp(clock.now().into_system());
    res
  }

  pub async fn spawn_inner<Handler>(
    &self,
    task: Handler,
    user: Option<UserIdRef>,
    producer_span: Option<TraceParent>,
  ) -> Result<
    (
      StoreJob,
      TaskHandle<<Handler as Task<&mut JobContext<'_, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>>>::Output>,
    ),
    WeakError,
  >
  where
    for<'cx> Handler: 'reg
      + Task<&'cx mut JobContext<'cx, 'reg, TyClock, TyJobStore, TyTracer, TyExtra>>
      + WriteOpaque<OpaqueTask>
      + Send
      + Sync,
  {
    if !self.registry.contains_key(Handler::NAME) {
      return Err(WeakError::new(format!(
        "failed to spawn task non-registered handler {:?}",
        Handler::NAME
      )));
    }
    let now = self.clock.clock().now();
    let store_job: StoreJob = self
      .job_store
      .job_store()
      .create_job(store::CreateJob {
        now,
        user,
        producer_span,
        kind: Handler::NAME.parse().expect("invalid task kind"),
        kind_version: Handler::VERSION,
        task: task.write_opaque().map_err(WeakError::wrap)?,
      })
      .await
      .map_err(WeakError::wrap)?;
    self.job_created.notify_one();
    let handle = TaskHandle::new(store_job.task.id);
    Ok((store_job, handle))
  }

  /// Get the current state for the provided handle, without waiting on completion
  ///
  /// - If the task has completed, returns `Ok(TaskPoll::Ready(T))`.
  /// - If the task has not yet completed, returns `Ok(TaskPoll::Pending)`
  /// - An `Err(_)` return value indicates a serious unexpected error (unreachable database or corrupted data).
  pub async fn try_join<T>(&self, handle: TaskHandle<T>) -> Result<TaskPoll<T>, WeakError>
  where
    T: ReadOpaque<OpaqueValue>,
  {
    let store_task: StoreTask<OpaqueTask, OpaqueValue> = self
      .job_store
      .job_store()
      .get_task(store::GetTask { id: handle.id })
      .await
      .map_err(WeakError::wrap)?;
    Ok(match store_task.output {
      Some(out) => TaskPoll::Ready(T::read_opaque(&out).map_err(WeakError::wrap)?),
      None => TaskPoll::Pending,
    })
  }

  /// Wait on the provided task to complete, then return its output.
  ///
  /// - Once the task completes, return `Ok(T)`.
  /// - An `Err(_)` return value indicates a serious unexpected error (unreachable database or corrupted data).
  pub async fn join<T>(&self, handle: TaskHandle<T>) -> Result<T, WeakError>
  where
    T: ReadOpaque<OpaqueValue>,
  {
    // this probably deserves some careful analysis to make sure it works fine
    // I (demurgos) wrote an impl that seems fine, but I did not check too much in depth

    // start with an optimistic get. It may actually not be useful / maybe a bad idea.
    match self.try_join(handle).await {
      Err(e) => Err(e),
      Ok(TaskPoll::Ready(out)) => Ok(out),
      Ok(TaskPoll::Pending) => {
        // if the task completes while we're at this point (after checking the DB, before getting the entry lock)
        // then it won't be triggered; that's why we do a `try_join` again updating the map.
        let mut receiver = match self.join_channels.entry(handle.id) {
          Entry::Occupied(e) => e.get().subscribe(),
          Entry::Vacant(e) => {
            let (sender, receiver) = broadcast::channel::<OpaqueValue>(1);
            e.insert(sender);
            receiver
          }
        };

        let channel_fut = async move {
          let out = receiver.recv().await.map_err(WeakError::wrap)?;
          T::read_opaque(&out).map_err(WeakError::wrap)
        };

        let try_join_fut = async {
          match self.try_join(handle).await {
            Err(e) => Err(e),
            Ok(TaskPoll::Ready(out)) => Ok(out),
            Ok(TaskPoll::Pending) => core::future::pending().await, // still nothing in the db, rely on the channel for completion
          }
        };

        tokio::select! {
          out = channel_fut => out,
          out = try_join_fut => out,
        }
      }
    }
  }

  /// Execute all tasks that are currently ready
  pub async fn tick(&self) -> Result<TickSummary, TickError> {
    let clock = self.clock.clock();
    let now = clock.now();
    let span = self.tracer.build(
      self
        .tracer
        .span_builder("JobRuntime::tick")
        .with_start_time(now.into_system()),
    );
    let ocx = opentelemetry::Context::current_with_span(span);
    let res = self.tick_inner().with_context(ocx.clone()).await;
    let span = ocx.span();
    span.set_status(match res.as_ref() {
      Ok(v) => {
        span.set_attribute(KeyValue::new("task_status.complete", i64::from(v.complete)));
        span.set_attribute(KeyValue::new("task_status.available", i64::from(v.available)));
        span.set_attribute(KeyValue::new("task_status.blocked", i64::from(v.blocked)));
        Status::Ok
      }
      Err(e) => Status::Error {
        description: Cow::Owned(format!("{}", DisplayErrorChain(e))),
      },
    });
    span.end_with_timestamp(clock.now().into_system());
    res
  }

  async fn tick_inner(&self) -> Result<TickSummary, TickError> {
    const MAX_ITERATION: usize = 1000;
    const MAX_COUNT: u32 = 1000;

    let clock = self.clock.clock();
    let mut summary = TickSummary {
      complete: 0,
      available: 0,
      blocked: 0,
    };

    let mut tick: Option<Tick> = None;

    self
      .job_store
      .job_store()
      .on_timer(store::OnTimer { now: clock.now() })
      .await?;

    for _ in 0..MAX_ITERATION {
      let tasks: Listing<StoreTask<_>> = {
        let query = store::GetTasks {
          status: Some(TaskStatus::Available),
          skip_polled: tick,
          offset: 0,
          limit: MAX_COUNT,
        };
        self
          .job_store
          .job_store()
          .get_tasks(query)
          .await
          .map_err(|e| TickError::GetTasks(e, query))?
      };
      if tasks.count == 0 {
        return Ok(summary);
      }
      // Create new ticks lazily to slow down salt repeats
      let tick = tick.get_or_insert_with(|| Tick {
        time: clock.now(),
        // Wrapping behavior is guaranteed. This call returns the value before the increment, this is not a problem
        // as this is the only place where we access `self.tick_salt`.
        salt: TickSalt::new(self.tick_salt.fetch_add(1, core::sync::atomic::Ordering::SeqCst))
          .expect("`TickSalt` accepts all `u8` values, the constructor never fails"), // TODO Infallible constructor
      });
      let tick = *tick;
      // todo: exec the jobs concurrently
      for store_task in tasks.items {
        let res = self.tick_one(tick, store_task).await?;
        match res.status {
          TaskStatus::Available => summary.available += 1,
          TaskStatus::Blocked => summary.blocked += 1,
          TaskStatus::Complete => summary.complete += 1,
        }
      }
    }
    Err(TickError::Stuck)
  }

  /// Run a tick for a single task
  async fn tick_one(
    &self,
    tick: Tick,
    store_task: StoreTask<OpaqueTask, OpaqueValue>,
  ) -> Result<TickOneSummary, TickError> {
    let clock = self.clock.clock();
    let now = clock.now();
    let span = self.tracer.build({
      let mut builder = self
        .tracer
        .span_builder("JobRuntime::tick_one")
        .with_kind(SpanKind::Consumer)
        .with_attributes([KeyValue::new("task.id", store_task.id.to_string())])
        .with_start_time(now.into_system());
      if let Some(producer_span) = store_task.job.producer_span {
        builder = builder.with_links(vec![opentelemetry::trace::Link::with_context(
          producer_span.into_span_context(),
        )]);
      }
      builder
    });
    let ocx = opentelemetry::Context::current_with_span(span);
    let res = self.tick_one_inner(tick, store_task).with_context(ocx.clone()).await;
    let span = ocx.span();
    span.set_status(match res.as_ref() {
      Ok(v) => {
        span.set_attribute(KeyValue::new("status", v.status.as_str()));
        Status::Ok
      }
      Err(e) => Status::Error {
        description: Cow::Owned(format!("{}", DisplayErrorChain(e))),
      },
    });
    span.end_with_timestamp(clock.now().into_system());
    res
  }

  async fn tick_one_inner(
    &self,
    tick: Tick,
    store_task: StoreTask<OpaqueTask, OpaqueValue>,
  ) -> Result<TickOneSummary, TickError> {
    let task_rev_id = store_task.rev_id();
    let handler = self
      .registry
      .get(store_task.kind.as_str())
      .ok_or_else(|| TickError::MissingHandler(store_task.to_short()))?;
    let handler = &**handler;
    let mut task = store_task.state;
    let task_id = task_rev_id.id;
    let mut starvation = store_task.starvation;
    let mut timers = HashSet::new();
    let mut context = JobContext {
      // task_id,
      timers: &mut timers,
      starvation: &mut starvation,
      runtime: self,
    };
    let poll = handler.call2(&mut task, &mut context).await;
    let cmd: store::UpdateTask<_, _> = match poll {
      Ok(TaskPoll::Ready(value)) => {
        // todo: move the send after the DB write (for integrity)
        if let Entry::Occupied(e) = self.join_channels.entry(task_id) {
          // we ignore errors: they can only happen if there is no active receiver
          // this is not a problem for us (it just means there's no active join handle)
          let _ = e.get().send(value.clone());
          e.remove();
        }
        store::UpdateTask {
          rev_id: task_rev_id,
          tick,
          status: TaskStatus::Complete,
          starvation,
          state: task,
          output: Some(value),
        }
      }
      Ok(TaskPoll::Pending) => store::UpdateTask {
        rev_id: task_rev_id,
        tick,
        status: if timers.is_empty() {
          TaskStatus::Available
        } else {
          TaskStatus::Blocked
        },
        starvation,
        state: task,
        output: None,
      },
      Err(e) => return Err(TickError::CallTask(e, task_id)),
    };

    let summary = TickOneSummary { status: cmd.status };

    self
      .job_store
      .job_store()
      .update_task(cmd)
      .await
      .map_err(|e| TickError::UpdateTask(e, store_task.id))?;
    for timer in timers {
      self
        .register_timer(task_id, timer)
        .await
        .map_err(|e| TickError::CreateTimer(e, task_id, timer))?;
    }
    Ok(summary)
  }

  pub async fn wait_for_available(&self) -> Result<(), WeakError> {
    let job_created = self.job_created.notified();
    {
      let query = store::GetTasks {
        status: Some(TaskStatus::Available),
        skip_polled: None,
        offset: 0,
        limit: 1,
      };
      let available = self
        .job_store
        .job_store()
        .get_tasks(query)
        .await
        .map_err(WeakError::wrap)?;
      if available.count > 0 {
        return Ok(());
      }
    };
    let next_timer = self
      .job_store
      .job_store()
      .next_timer(NextTimer {})
      .await
      .map_err(WeakError::wrap)?;
    if let Some(next_timer) = next_timer {
      let next_timer = self.clock.scheduler().schedule(next_timer);
      let next_timer = pin!(next_timer);
      let job_created = pin!(job_created);
      select(next_timer, job_created).await;
    } else {
      job_created.await;
    };
    Ok(())
  }

  pub(crate) async fn register_timer(&self, task_id: TaskId, deadline: Instant) -> Result<(), store::CreateTimerError> {
    self
      .job_store
      .job_store()
      .create_timer(store::CreateTimer { task_id, deadline })
      .await
  }

  /// Create a new sleep task for the given duration
  ///
  /// The sleep is inactive until first polled
  pub fn sleep(&self, duration: Duration) -> Sleep {
    Sleep::until(self.clock.clock().now() + duration)
  }
}

mod private {
  pub trait Sealed {}
}

pub trait TaskCx: private::Sealed + Sync + Send {
  #[must_use]
  fn now(&self) -> Instant;

  #[must_use]
  fn sleep_until(&self, deadline: Instant) -> Sleep;

  #[must_use]
  fn sleep(&self, duration: Duration) -> Sleep {
    self.sleep_until(self.now() + duration)
  }

  fn register_timer(&mut self, deadline: Instant);

  fn reset_starvation(&mut self);

  fn inc_starvation(&mut self);

  type Extra: Send + Sync + ?Sized;

  fn extra(&self) -> &Self::Extra;
}

pub struct JobContext<'cx, 'reg, TyClock, TyJobStore, TyTracer, TyExtra> {
  // task_id: TaskId,
  // Ideally this should be `timers: HashSet<Instant>` but it caused me some issues with lifetimes (as of Rust 1.72)
  timers: &'cx mut HashSet<Instant>,
  starvation: &'cx mut i32,
  runtime: &'cx JobRuntime<'reg, TyClock, TyJobStore, TyTracer, TyExtra>,
}

impl<TyClock, TyJobStore, TyTracer, TyExtra> private::Sealed
  for JobContext<'_, '_, TyClock, TyJobStore, TyTracer, TyExtra>
{
}

impl<TyClock, TyJobStore, TyTracer, TyExtra> TaskCx for JobContext<'_, '_, TyClock, TyJobStore, TyTracer, TyExtra>
where
  TyClock: SchedulerRef,
  TyJobStore: JobStoreRef<OpaqueTask, OpaqueValue> + Send + Sync,
  TyExtra: Send + Sync,
  Self: Sync + Send,
{
  fn now(&self) -> Instant {
    self.runtime.clock.clock().now()
  }

  fn sleep_until(&self, deadline: Instant) -> Sleep {
    Sleep::until(deadline)
  }

  fn register_timer(&mut self, deadline: Instant) {
    self.timers.insert(deadline);
  }

  fn reset_starvation(&mut self) {
    *self.starvation = 0;
  }

  fn inc_starvation(&mut self) {
    *self.starvation += 1;
  }

  type Extra = TyExtra;

  fn extra(&self) -> &Self::Extra {
    &self.runtime.extra
  }
}
