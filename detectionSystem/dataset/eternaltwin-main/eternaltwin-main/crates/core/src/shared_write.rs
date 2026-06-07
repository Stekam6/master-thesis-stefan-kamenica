use std::io;
use std::sync::Mutex;

pub trait SharedWrite: Send + Sync {
  fn write_atomic(&self, bytes: &[u8]) -> io::Result<()>;

  fn flush(&self) -> io::Result<()>;
}

impl<W: io::Write + Send> SharedWrite for Mutex<W> {
  fn write_atomic(&self, bytes: &[u8]) -> io::Result<()> {
    self.lock().unwrap().write_all(bytes)
  }

  fn flush(&self) -> io::Result<()> {
    self.lock().unwrap().flush()
  }
}

// Macro for internally-locked types which don't need an extra Mutex.
macro_rules! impl_shared_write_raw {
  ($type:ty) => {
    impl SharedWrite for $type {
      fn write_atomic(&self, buf: &[u8]) -> io::Result<()> {
        io::Write::write_all(&mut { self }, buf)
      }

      fn flush(&self) -> io::Result<()> {
        io::Write::flush(&mut { self })
      }
    }
  };
}

impl_shared_write_raw!(io::Stdout);
impl_shared_write_raw!(io::Stderr);
impl_shared_write_raw!(io::Sink);
