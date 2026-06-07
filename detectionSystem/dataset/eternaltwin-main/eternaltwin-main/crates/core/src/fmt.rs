use core::fmt;

/// Small work-around for the fact that [`Vec<u8>`] doesn't implement [`fmt::Write`].
#[repr(transparent)]
pub struct FmtBuffer(Vec<u8>);

impl FmtBuffer {
  #[inline]
  pub fn from_vec(vec: &mut Vec<u8>) -> &mut Self {
    // SAFETY: Self is repr(transparent), so layouts are compatible.
    unsafe { core::mem::transmute(vec) }
  }

  #[inline]
  pub fn write_fmt(&mut self, args: fmt::Arguments<'_>) -> fmt::Result {
    fmt::Write::write_fmt(self, args)
  }
}

impl fmt::Write for FmtBuffer {
  #[inline]
  fn write_str(&mut self, s: &str) -> fmt::Result {
    self.0.extend_from_slice(s.as_bytes());
    Ok(())
  }
}
