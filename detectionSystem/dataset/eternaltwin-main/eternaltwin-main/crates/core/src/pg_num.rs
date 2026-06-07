#[cfg(feature = "sqlx-postgres")]
use sqlx::{Postgres, postgres};

#[derive(Debug, Copy, Clone, Ord, PartialOrd, Eq, PartialEq)]
pub struct PgU8(u8);

impl PgU8 {
  pub const fn new(v: u8) -> Self {
    Self(v)
  }

  pub const fn get(self) -> u8 {
    self.0
  }
}

impl From<u8> for PgU8 {
  fn from(v: u8) -> Self {
    Self(v)
  }
}

impl From<PgU8> for u8 {
  fn from(v: PgU8) -> Self {
    v.0
  }
}

impl From<PgU8> for i64 {
  fn from(v: PgU8) -> Self {
    v.0.into()
  }
}

#[cfg(feature = "sqlx-postgres")]
impl sqlx::Type<Postgres> for PgU8 {
  fn type_info() -> postgres::PgTypeInfo {
    postgres::PgTypeInfo::with_name("u8")
  }

  fn compatible(ty: &postgres::PgTypeInfo) -> bool {
    *ty == <Self as ::sqlx::Type<Postgres>>::type_info() || *ty == <i16 as sqlx::Type<Postgres>>::type_info()
  }
}

#[cfg(feature = "sqlx-postgres")]
impl<'r> sqlx::Decode<'r, Postgres> for PgU8 {
  fn decode(value: postgres::PgValueRef<'r>) -> Result<Self, sqlx::error::BoxDynError> {
    let v: i16 = <i16 as sqlx::Decode<Postgres>>::decode(value)?;
    let v: u8 = v.try_into().expect("invalid Postgres U8 value");
    Ok(v.into())
  }
}

#[cfg(feature = "sqlx-postgres")]
impl sqlx::Encode<'_, Postgres> for PgU8 {
  fn encode_by_ref(
    &self,
    buf: &mut postgres::PgArgumentBuffer,
  ) -> Result<sqlx::encode::IsNull, sqlx::error::BoxDynError> {
    let v: i16 = u8::from(*self).into();
    <i16 as sqlx::Encode<'_, Postgres>>::encode(v, buf)
  }
}

#[derive(Debug, Copy, Clone, Ord, PartialOrd, Eq, PartialEq)]
pub struct PgU16(u16);

impl PgU16 {
  pub const fn new(v: u16) -> Self {
    Self(v)
  }

  pub const fn get(self) -> u16 {
    self.0
  }
}

impl From<u16> for PgU16 {
  fn from(v: u16) -> Self {
    Self(v)
  }
}

impl From<PgU16> for u16 {
  fn from(v: PgU16) -> Self {
    v.0
  }
}

impl From<PgU16> for i64 {
  fn from(v: PgU16) -> Self {
    v.0.into()
  }
}

#[cfg(feature = "sqlx-postgres")]
impl sqlx::Type<Postgres> for PgU16 {
  fn type_info() -> postgres::PgTypeInfo {
    postgres::PgTypeInfo::with_name("u16")
  }

  fn compatible(ty: &postgres::PgTypeInfo) -> bool {
    *ty == <Self as ::sqlx::Type<Postgres>>::type_info() || *ty == <i32 as sqlx::Type<Postgres>>::type_info()
  }
}

#[cfg(feature = "sqlx-postgres")]
impl<'r> sqlx::Decode<'r, Postgres> for PgU16 {
  fn decode(value: postgres::PgValueRef<'r>) -> Result<Self, sqlx::error::BoxDynError> {
    let v: i32 = <i32 as sqlx::Decode<Postgres>>::decode(value)?;
    let v: u16 = v.try_into().expect("invalid Postgres U16 value");
    Ok(v.into())
  }
}

#[cfg(feature = "sqlx-postgres")]
impl sqlx::Encode<'_, Postgres> for PgU16 {
  fn encode_by_ref(
    &self,
    buf: &mut postgres::PgArgumentBuffer,
  ) -> Result<sqlx::encode::IsNull, sqlx::error::BoxDynError> {
    let v: i32 = u16::from(*self).into();
    <i32 as sqlx::Encode<'_, Postgres>>::encode(v, buf)
  }
}

#[derive(Debug, Copy, Clone, Ord, PartialOrd, Eq, PartialEq)]
pub struct PgU32(u32);

impl PgU32 {
  pub const fn new(v: u32) -> Self {
    Self(v)
  }

  pub const fn get(self) -> u32 {
    self.0
  }
}

impl From<u32> for PgU32 {
  fn from(v: u32) -> Self {
    Self(v)
  }
}

impl From<PgU32> for u32 {
  fn from(v: PgU32) -> Self {
    v.0
  }
}

impl From<PgU32> for i64 {
  fn from(v: PgU32) -> Self {
    v.0.into()
  }
}

#[cfg(feature = "sqlx-postgres")]
impl sqlx::Type<Postgres> for PgU32 {
  fn type_info() -> postgres::PgTypeInfo {
    postgres::PgTypeInfo::with_name("u32")
  }

  fn compatible(ty: &postgres::PgTypeInfo) -> bool {
    *ty == <Self as ::sqlx::Type<Postgres>>::type_info() || *ty == <i64 as sqlx::Type<Postgres>>::type_info()
  }
}

#[cfg(feature = "sqlx-postgres")]
impl<'r> sqlx::Decode<'r, Postgres> for PgU32 {
  fn decode(value: postgres::PgValueRef<'r>) -> Result<Self, sqlx::error::BoxDynError> {
    let v: i64 = <i64 as sqlx::Decode<Postgres>>::decode(value)?;
    let v: u32 = v.try_into().expect("invalid Postgres U32 value");
    Ok(v.into())
  }
}

#[cfg(feature = "sqlx-postgres")]
impl sqlx::Encode<'_, Postgres> for PgU32 {
  fn encode_by_ref(
    &self,
    buf: &mut postgres::PgArgumentBuffer,
  ) -> Result<sqlx::encode::IsNull, sqlx::error::BoxDynError> {
    let v: i64 = u32::from(*self).into();
    <i64 as sqlx::Encode<'_, Postgres>>::encode(v, buf)
  }
}
