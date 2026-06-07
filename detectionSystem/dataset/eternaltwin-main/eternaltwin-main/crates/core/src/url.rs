use std::collections::HashMap;
use std::net::{IpAddr, Ipv4Addr, Ipv6Addr};
use std::num::NonZeroUsize;
use url::Url;
use xslice::{Extent, XbstrRef, XstrRef};

const AT_SIGN_BYTE: u8 = b'@';

pub struct UrlTemplate<S = String> {
  inner: S,
}

impl UrlTemplate<String> {
  pub const fn const_len(&self) -> usize {
    self.inner.len()
  }
}

impl UrlTemplate<&str> {
  pub const fn const_len(&self) -> usize {
    self.inner.len()
  }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, thiserror::Error)]
#[error("invalid URL template: syntax error")]
pub struct UrlTemplateParseError;

pub struct UrlTemplateRecord<S> {
  template: UrlTemplate<S>,
  components: UrlTemplateComponents<Extent>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
struct UrlTemplateComponents<T> {
  scheme: T,
  authority: AuthorityComponents<T>,
  resource: ResourceComponents<T>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
struct AuthorityComponents<T> {
  credentials: Option<CredentialsComponents<T>>,
  socket: SocketComponents<T>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
struct CredentialsComponents<T> {
  username: T,
  password: Option<T>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
struct SocketComponents<T> {
  host: (T, HostInternal),
  port: Option<(T, u16)>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
enum HostInternal {
  Domain,
  Ip(IpAddr),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
pub enum Host<'s> {
  Domain(&'s str),
  Ip(IpAddr),
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord)]
struct ResourceComponents<T> {
  path: T,
  query: Option<T>,
  fragment: Option<T>,
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, thiserror::Error)]
pub enum UrlTemplateRenderError {
  #[error("invalid URL root")]
  UrlRoot,
  #[error("invalid URL path syntax")]
  PathSyntax,
  #[error("path contains invalid UTF-8 bytes")]
  Utf8,
}

impl UrlTemplateRecord<&'_ str> {
  pub fn render(&self, params: &HashMap<String, String>) -> Result<Url, UrlTemplateRenderError> {
    let mut result = Url::parse(self.root()).map_err(|_| UrlTemplateRenderError::UrlRoot)?;
    let mut remaining = XbstrRef::new(self.path().as_bytes());
    let mut rendered_path = String::new();
    loop {
      match remaining.split_first_checked() {
        None => {
          break;
        }
        Some((b'/', rest)) => match parse_path_segment(rest) {
          Ok((rest, segment)) => {
            remaining = rest;
            match segment {
              PathSegment::Literal(lit) => {
                rendered_path.push('/');
                rendered_path.push_str(str::from_utf8(lit.get()).map_err(|_| UrlTemplateRenderError::Utf8)?)
              }
              PathSegment::Variable(var) => {
                let var_name = str::from_utf8(var.get()).map_err(|_| UrlTemplateRenderError::Utf8)?;
                let var_value: Option<&str> = params.get(var_name).map(|v| v.as_str());
                if let Some(var_value) = var_value {
                  rendered_path.push('/');
                  for b in var_value.bytes() {
                    if PathPercentEncodeSet::SET.contains(b) {
                      let [low, high] = byte_to_upper_hex(b);
                      rendered_path.push('%');
                      rendered_path.push(low);
                      rendered_path.push(high);
                    } else {
                      rendered_path.push(char::from(b));
                    }
                  }
                }
              }
            }
          }
          Err(_) => return Err(UrlTemplateRenderError::PathSyntax),
        },
        Some(_) => {
          return Err(UrlTemplateRenderError::PathSyntax);
        }
      }
    }
    result.set_path(&rendered_path);
    Ok(result)
  }
}

impl<'input> UrlTemplateRecord<&'input str> {
  pub const fn parse(input: &'input str) -> Result<Self, UrlTemplateParseError> {
    match UrlTemplateRecord::<&'input [u8]>::parse_bytes(input.as_bytes()) {
      Err(err) => Err(err),
      Ok(bytes) => Ok(Self {
        template: UrlTemplate { inner: input },
        components: bytes.components,
      }),
    }
  }

  pub const fn scheme(&self) -> &str {
    match XstrRef::new(self.template.inner).sub_slice_checked(self.components.scheme) {
      None => panic!("`scheme` extent is valid"),
      Some(s) => s.get(),
    }
  }

  pub const fn username(&self) -> Option<&str> {
    match self.components.authority.credentials {
      None => None,
      Some(credentials) => Some(
        match XstrRef::new(self.template.inner).sub_slice_checked(credentials.username) {
          None => panic!("`username` extent is valid"),
          Some(s) => s.get(),
        },
      ),
    }
  }

  pub const fn password(&self) -> Option<&str> {
    match self.components.authority.credentials {
      None => None,
      Some(credentials) => match credentials.password {
        None => None,
        Some(password) => Some(match XstrRef::new(self.template.inner).sub_slice_checked(password) {
          None => panic!("`password` extent is valid"),
          Some(s) => s.get(),
        }),
      },
    }
  }

  pub const fn host_str(&self) -> &str {
    match XstrRef::new(self.template.inner).sub_slice_checked(self.components.authority.socket.host.0) {
      None => panic!("`host` extent is valid"),
      Some(s) => s.get(),
    }
  }

  pub const fn host(&self) -> Host<'_> {
    let (extent, kind) = self.components.authority.socket.host;
    match kind {
      HostInternal::Domain => match XstrRef::new(self.template.inner).sub_slice_checked(extent) {
        None => panic!("`host` extent is valid"),
        Some(s) => Host::Domain(s.get()),
      },
      HostInternal::Ip(addr) => Host::Ip(addr),
    }
  }

  pub const fn port_str(&self) -> Option<&str> {
    match self.components.authority.socket.port {
      None => None,
      Some((port_extent, _)) => Some(match XstrRef::new(self.template.inner).sub_slice_checked(port_extent) {
        None => panic!("`port` extent is valid"),
        Some(s) => s.get(),
      }),
    }
  }

  pub const fn port(&self) -> Option<u16> {
    match self.components.authority.socket.port {
      None => None,
      Some((_, port)) => Some(port),
    }
  }

  pub const fn path(&self) -> &str {
    match XstrRef::new(self.template.inner).sub_slice_checked(self.components.resource.path) {
      None => panic!("`path` extent is valid"),
      Some(s) => s.get(),
    }
  }

  /// Get the URL, without the resource part
  pub const fn root(&self) -> &str {
    let root_end = match self.components.resource.path.start() {
      None => self.template.const_len(),
      Some(start) => {
        let mut end = start.saturating_add(1);
        if end > self.template.const_len() {
          end = self.template.const_len();
        }
        end
      }
    };
    let extent = Extent::new_to(root_end);
    match XstrRef::new(self.template.inner).sub_slice_checked(extent) {
      None => panic!("`path` extent is valid"),
      Some(s) => s.get(),
    }
  }
}

impl<'input> UrlTemplateRecord<&'input [u8]> {
  const fn parse_bytes(input: &'input [u8]) -> Result<Self, UrlTemplateParseError> {
    let components = match parse_url_template(XbstrRef::new(input)) {
      Ok(components) => components,
      Err(err) => return Err(err),
    };
    let components: UrlTemplateComponents<Extent> = UrlTemplateComponents {
      scheme: components.scheme.extent(),
      authority: AuthorityComponents {
        credentials: match components.authority.credentials {
          None => None,
          Some(credentials) => Some(CredentialsComponents {
            username: credentials.username.extent(),
            password: match credentials.password {
              None => None,
              Some(password) => Some(password.extent()),
            },
          }),
        },
        socket: SocketComponents {
          host: {
            let (host_str, host) = components.authority.socket.host;
            (host_str.extent(), host)
          },
          port: match components.authority.socket.port {
            None => None,
            Some((port_str, port_value)) => Some((port_str.extent(), port_value)),
          },
        },
      },
      resource: ResourceComponents {
        path: components.resource.path.extent(),
        query: match components.resource.query {
          None => None,
          Some(query) => Some(query.extent()),
        },
        fragment: match components.resource.fragment {
          None => None,
          Some(fragment) => Some(fragment.extent()),
        },
      },
    };
    // let input_start = input.as_ptr() as usize;
    // let scheme_start = components.scheme.as_ptr() as usize;
    // let scheme_end = scheme_start + components.scheme.len();
    // let scheme = scheme_start..scheme_end;
    // let host_start = components.authority.host.as_ptr() as usize;
    // let host_end = host_start + components.authority.host.len();

    // Components
    // scheme_end: u32,   // Before ':'
    // username_end: u32, // Before ':' (if a password is given) or '@' (if not)
    // host_start: u32,
    // host_end: u32,
    // host: HostInternal,
    // port: Option<u16>,
    // path_start: u32,             // Before initial '/', if any
    // query_start: Option<u32>,    // Before '?', unlike Position::QueryStart
    // fragment_start: Option<u32>, // Before '#', unlike Position::FragmentStart

    Ok(Self {
      template: UrlTemplate { inner: input },
      components,
    })
  }
}

const fn parse_url_template(input: XbstrRef<'_>) -> Result<UrlTemplateComponents<XbstrRef<'_>>, UrlTemplateParseError> {
  let (remaining, scheme) = match scan_required_normalized_scheme(input) {
    Ok(result) => result,
    Err(err) => return Err(err),
  };
  if matches!(scheme.get(), b"file") {
    if !matches!(scheme.get(), &[b'/', b'/', ..]) {
      return Err(UrlTemplateParseError);
    }
    parse_file_url_template(remaining)
  } else if matches!(scheme.get(), b"ftp" | b"http" | b"https" | b"ws" | b"wss") {
    parse_special_url_template(remaining, scheme)
  } else if matches!(scheme.get(), &[b'/', ..]) {
    parse_regular_url_template(remaining)
  } else {
    parse_opaque_url_template(remaining)
  }
}

/// Scan the scheme at the start of `input`.
///
/// - Success if the string starts with a valid scheme:
///   - the first char is a lowercase ASCII alpha
///   - the following chars are lowercase ASCII alphas, digits, '+', '-', or '.'
/// - the scheme is followed by `:`
/// - if the scheme is missing or invalid, an error is returned
/// - if valid, this returns the offset of separator `:`
///   - the normalized scheme is the substring `&input[0..result]`
///   - the rest includes the remainder bytes, _without_ the `:` separator
const fn scan_required_normalized_scheme(
  input: XbstrRef<'_>,
) -> Result<(XbstrRef<'_>, XbstrRef<'_>), UrlTemplateParseError> {
  // This is based on the `scheme start` and `scheme` states from
  // [the WHATWG URL spec](https://url.spec.whatwg.org/#concept-basic-url-parser)
  // with `state override` unspecified and `no scheme` treated as a failure.
  match input.split_first_checked() {
    Some((b'a'..=b'z', rest)) => {
      // scheme state
      let mut scheme_len: NonZeroUsize = NonZeroUsize::MIN;
      let mut remaining: XbstrRef<'_> = rest;
      loop {
        match remaining.split_first_checked() {
          Some((b'a'..=b'z' | b'0'..=b'9' | b'+' | b'-' | b'.', rest)) => {
            scheme_len = match scheme_len.checked_add(1) {
              Some(scheme_len) => scheme_len,
              None => panic!("unreachable: `scheme_len <= input.len()` and `input.len()` fits in `usize`"),
            };
            remaining = rest;
          }
          Some((b':', rest)) => {
            return Ok((
              rest,
              input
                .sub_slice_to_checked(scheme_len.get())
                .expect("`scheme_len < input.len()`"),
            ));
          }
          _ => {
            // in the whatwg URL spec, this should transition to the `no scheme` state
            return Err(UrlTemplateParseError);
          }
        }
      }
    }
    _ => {
      // in the whatwg URL spec, this should transition to the `no scheme` state
      Err(UrlTemplateParseError)
    }
  }
}

struct AuthorityScan<'input> {
  credentials: Option<XbstrRef<'input>>,
  host: XbstrRef<'input>,
}

/// Scan the URL authority (credentials and host) at the start of `input`.
const fn scan_authority(input: XbstrRef<'_>) -> (XbstrRef<'_>, AuthorityScan<'_>) {
  let mut last_at_sign: Option<XbstrRef<'_>> = None;
  let mut remaining: XbstrRef<'_> = input;
  let mut host_start: XbstrRef<'_> = remaining;

  loop {
    match remaining.split_first_checked() {
      Some((AT_SIGN_BYTE, rest)) => {
        last_at_sign = Some(remaining);
        remaining = rest;
        host_start = remaining;
      }
      Some((b'\\' | b'/' | b'?' | b'#', _)) | None => {
        break;
      }
      Some((b'{', _)) => {
        // TODO: better support for where template params are allowed
        break;
      }
      Some((_, rest)) => {
        remaining = rest;
      }
    }
  }

  let credentials: Option<XbstrRef<'_>> = match last_at_sign {
    None => None,
    Some(at_sign) => {
      let credentials_len: usize = input
        .len()
        .checked_sub(at_sign.len())
        .expect("at_sign.len() <= input.len()");
      Some(
        input
          .sub_slice_to_checked(credentials_len)
          .expect("credentials_len <= input.len()"),
      )
    }
  };

  let host: XbstrRef<'_> = {
    let host_len: usize = host_start
      .len()
      .checked_sub(remaining.len())
      .expect("remaining.len() <= host_start.len()");
    host_start
      .sub_slice_to_checked(host_len)
      .expect("host_len <= host_start.len()")
  };

  (remaining, AuthorityScan { credentials, host })
}

const fn parse_file_url_template(
  _input: XbstrRef<'_>,
) -> Result<UrlTemplateComponents<XbstrRef<'_>>, UrlTemplateParseError> {
  // todo: implement support
  Err(UrlTemplateParseError)
}

const fn parse_special_url_template<'input>(
  input: XbstrRef<'input>,
  scheme: XbstrRef<'input>,
) -> Result<UrlTemplateComponents<XbstrRef<'input>>, UrlTemplateParseError> {
  let mut remaining = input;
  match remaining.split_at_checked(2) {
    Some((separator, rest)) if matches!(separator.get(), &[b'/', b'/']) => {
      remaining = rest;
    }
    _ => {
      return Err(UrlTemplateParseError);
    }
  }
  if matches!(remaining.get(), &[b'/' | b'\\', ..]) {
    return Err(UrlTemplateParseError);
  }
  let (remaining, AuthorityScan { credentials, host }) = scan_authority(remaining);

  let credentials = match credentials {
    None => None,
    Some(credentials) => match parse_credentials(credentials) {
      Err(e) => return Err(e),
      Ok(credentials) => Some(CredentialsComponents {
        username: credentials.username,
        password: credentials.password,
      }),
    },
  };

  let socket = match parse_socket(host) {
    Err(e) => return Err(e),
    Ok(socket) => socket,
  };

  let resource = match parse_resource(remaining) {
    Err(e) => return Err(e),
    Ok(socket) => socket,
  };

  Ok(UrlTemplateComponents {
    scheme,
    authority: AuthorityComponents { socket, credentials },
    resource,
  })
}

const fn parse_regular_url_template(
  _input: XbstrRef<'_>,
) -> Result<UrlTemplateComponents<XbstrRef<'_>>, UrlTemplateParseError> {
  // todo: implement support
  Err(UrlTemplateParseError)
}

const fn parse_opaque_url_template(
  _input: XbstrRef<'_>,
) -> Result<UrlTemplateComponents<XbstrRef<'_>>, UrlTemplateParseError> {
  // todo: implement support
  Err(UrlTemplateParseError)
}

struct Credentials<'input> {
  username: XbstrRef<'input>,
  password: Option<XbstrRef<'input>>,
}

const fn parse_credentials(input: XbstrRef<'_>) -> Result<Credentials<'_>, UrlTemplateParseError> {
  let mut username_end: XbstrRef<'_> = XbstrRef::EMPTY;
  let mut password_start: Option<XbstrRef<'_>> = None;
  let mut remaining: XbstrRef<'_> = input;
  loop {
    match remaining.split_first_checked() {
      None => break,
      Some((b':', rest)) => {
        if password_start.is_some() {
          return Err(UrlTemplateParseError);
        } else {
          username_end = remaining;
          remaining = rest;
          password_start = Some(remaining);
        }
      }
      Some((b'%', rest)) => match rest.get() {
        &[
          high @ (b'0'..=b'9' | b'A'..=b'F'),
          low @ (b'0'..=b'9' | b'A'..=b'F'),
          ..,
        ] => {
          let rest = rest.sub_slice_from_checked(2).expect("2 <= rest.len()");
          match parse_upper_hex_byte(high, low) {
            Some(byte) => {
              if UserinfoPercentEncodeSet::SET.contains(byte) {
                remaining = rest;
              } else {
                return Err(UrlTemplateParseError);
              }
            }
            None => panic!("unreachable: parsing the matched upper hex byte always succeeds"),
          }
        }
        _ => return Err(UrlTemplateParseError),
      },
      Some((c, rest)) => {
        if UserinfoPercentEncodeSet::SET.contains(c) {
          return Err(UrlTemplateParseError);
        }
        remaining = rest;
      }
    }
  }

  let password: Option<XbstrRef<'_>> = match password_start {
    None => None,
    Some(password_start) => {
      let password_len: usize = password_start
        .len()
        .checked_sub(remaining.len())
        .expect("remaining.len() <= password_start.len()");
      Some(
        password_start
          .sub_slice_to_checked(password_len)
          .expect("password_len <= password_start.len()"),
      )
    }
  };

  let username: XbstrRef<'_> = {
    let username_len: usize = input
      .len()
      .checked_sub(username_end.len())
      .expect("username_end.len() <= input.len()");
    input
      .sub_slice_to_checked(username_len)
      .expect("username_len <= input.len()")
  };

  Ok(Credentials { username, password })
}

const fn parse_socket(input: XbstrRef<'_>) -> Result<SocketComponents<XbstrRef<'_>>, UrlTemplateParseError> {
  let mut inside_brackets = false;
  let mut remaining: XbstrRef<'_> = input;
  let mut port: Option<(XbstrRef<'_>, u16)> = None;
  let mut hostname_end = XbstrRef::EMPTY;
  loop {
    match remaining.split_first_checked() {
      Some((b':', rest)) if !inside_brackets => {
        hostname_end = remaining;
        let (rest, (port_str, port_value)) = match parse_port(rest) {
          Ok(result) => result,
          Err(e) => return Err(e),
        };
        remaining = rest;
        port = Some((port_str, port_value));
        break;
      }
      None => {
        break;
      }
      Some((b'[', rest)) => {
        inside_brackets = true;
        remaining = rest;
      }
      Some((b']', rest)) => {
        inside_brackets = false;
        remaining = rest;
      }
      Some((b'%', rest)) => match rest.get() {
        &[
          high @ (b'0'..=b'9' | b'A'..=b'F'),
          low @ (b'0'..=b'9' | b'A'..=b'F'),
          ..,
        ] => {
          let rest = rest.sub_slice_from_checked(2).expect("2 <= rest.len()");
          match parse_upper_hex_byte(high, low) {
            Some(byte) => {
              if UserinfoPercentEncodeSet::SET.contains(byte) {
                remaining = rest;
              } else {
                return Err(UrlTemplateParseError);
              }
            }
            None => panic!("unreachable: parsing the matched upper hex byte always succeeds"),
          }
        }
        _ => return Err(UrlTemplateParseError),
      },
      Some((c, rest)) => {
        if UserinfoPercentEncodeSet::SET.contains(c) {
          return Err(UrlTemplateParseError);
        }
        remaining = rest;
      }
    }
  }
  if !remaining.len() == 0 {
    return Err(UrlTemplateParseError);
  }
  let hostname_len = input
    .len()
    .checked_sub(hostname_end.len())
    .expect("hostname_end.len() <= input.len()");
  let hostname = input
    .sub_slice_to_checked(hostname_len)
    .expect("hostname_len <= input.len()");

  let host_internal = match parse_host(hostname) {
    Err(e) => return Err(e),
    Ok(host_internal) => host_internal,
  };

  Ok(SocketComponents {
    host: (hostname, host_internal),
    port,
  })
}

const fn parse_host(input: XbstrRef<'_>) -> Result<HostInternal, UrlTemplateParseError> {
  if matches!(input.first(), Some(b'[')) {
    return if matches!(input.last(), Some(b']')) {
      Err(UrlTemplateParseError)
    } else {
      let inner = match input.sub_slice_checked(Extent::new(1, input.extent().len() - 2)) {
        Some(inner) => inner,
        None => panic!("unreachable: `input` has at least two different bytes so extracing the sub-slice succeeds"),
      };
      return match parse_ipv6_addr(inner) {
        Ok(addr) => Ok(HostInternal::Ip(IpAddr::V6(addr))),
        Err(err) => Err(err),
      };
    };
  }
  if let Ok(addr) = parse_percent_ipv4_addr(input) {
    return Ok(HostInternal::Ip(IpAddr::V4(addr)));
  };

  // todo: https://www.rfc-editor.org/rfc/rfc5894.html
  let mut remaining: XbstrRef<'_> = input;
  let mut last_is_dot = false;
  loop {
    match remaining.split_first_checked() {
      Some((b'a'..=b'z' | b'0'..=b'9' | b'-', rest)) => {
        last_is_dot = false;
        remaining = rest;
      }
      Some((b'.', rest)) => {
        if last_is_dot {
          return Err(UrlTemplateParseError);
        }
        last_is_dot = true;
        remaining = rest;
      }
      None => {
        break;
      }
      _ => return Err(UrlTemplateParseError),
    }
  }
  if last_is_dot {
    return Err(UrlTemplateParseError);
  }
  Ok(HostInternal::Domain)
}

const fn parse_ipv6_addr(_input: XbstrRef<'_>) -> Result<Ipv6Addr, UrlTemplateParseError> {
  // todo: implement support
  Err(UrlTemplateParseError)
}

const fn parse_percent_ipv4_addr(input: XbstrRef<'_>) -> Result<Ipv4Addr, UrlTemplateParseError> {
  let mut remaining = input;
  let mut parts: [u32; 4] = [0; 4];
  let mut part_index = 0;
  loop {
    let (rest, value) = match parse_percent_ipv4_number_prefix(remaining) {
      Ok(res) => res,
      Err(e) => return Err(e),
    };
    if part_index < parts.len() {
      parts[part_index] = value;
    } else {
      return Err(UrlTemplateParseError);
    }
    match parse_next_percent(rest) {
      Some(Err(e)) => return Err(e),
      None => {
        remaining = rest;
        break;
      }
      Some(Ok((rest, b'.'))) => {
        part_index += 1;
        remaining = rest;
      }
      Some(Ok((_, _))) => {
        return Err(UrlTemplateParseError);
      }
    }
  }
  if remaining.len() != 0 {
    return Err(UrlTemplateParseError);
  }

  let addr_bits: u32 = match part_index {
    0 => parts[0],
    1 => {
      if parts[0] <= 0xff && parts[1] <= 0x00ff_ffff {
        (parts[0] << 24) | parts[1]
      } else {
        return Err(UrlTemplateParseError);
      }
    }
    2 => {
      if parts[0] <= 0xff && parts[1] <= 0xff && parts[2] <= 0x0000_ffff {
        (parts[0] << 24) | (parts[1] << 16) | parts[2]
      } else {
        return Err(UrlTemplateParseError);
      }
    }
    3 => {
      if parts[0] <= 0xff && parts[1] <= 0xff && parts[2] <= 0xff && parts[3] <= 0xff {
        (parts[0] << 24) | (parts[1] << 16) | (parts[2] << 8) | parts[3]
      } else {
        return Err(UrlTemplateParseError);
      }
    }
    _ => return Err(UrlTemplateParseError),
  };
  Ok(Ipv4Addr::from_bits(addr_bits))
}

/// If `input` starts with (potentially percent-encoded) IPv4 number, parse and consume it.
///
/// Any remaining characters are returned, make sure to check that the rest is
/// empty if you expect _only_ an IPv4 number.
const fn parse_percent_ipv4_number_prefix(input: XbstrRef<'_>) -> Result<(XbstrRef<'_>, u32), UrlTemplateParseError> {
  let (mut remaining, is_hex) = match parse_opt_percent_hex_prefix(input) {
    Err(e) => return Err(e),
    Ok(res) => res,
  };
  let mut value: u32 = 0;
  if is_hex {
    loop {
      match parse_next_percent(remaining) {
        Some(Err(e)) => return Err(e),
        Some(Ok((rest, c @ (b'0'..=b'9' | b'A'..=b'F' | b'a'..=b'f')))) => {
          let nibble: u8 = match parse_hex_nibble(c) {
            Some(digit) => digit,
            None => panic!("unreachable: parsing the matched hex digit always succeeds"),
          };
          let new_value: Option<u32> = match value.checked_mul(16) {
            None => None,
            Some(value16) => value16.checked_add(nibble as u32),
          };
          value = match new_value {
            None => return Err(UrlTemplateParseError),
            Some(value) => value,
          };
          remaining = rest;
        }
        _ => break,
      }
    }
  } else {
    // decimal or octal
    let mut is_first = true;
    let mut is_octal = false;
    loop {
      match parse_next_percent(remaining) {
        Some(Err(e)) => return Err(e),
        Some(Ok((rest, b'0'))) if is_first => {
          is_octal = true;
          remaining = rest;
        }
        Some(Ok((rest, c @ (b'0'..=b'7')))) if is_octal => {
          let digit: u8 = c - b'0';
          let new_value: Option<u32> = match value.checked_mul(8) {
            None => None,
            Some(value8) => value8.checked_add(digit as u32),
          };
          value = match new_value {
            None => return Err(UrlTemplateParseError),
            Some(value) => value,
          };
          remaining = rest;
        }
        Some(Ok((rest, c @ (b'0'..=b'9')))) if !is_octal => {
          let digit: u8 = c - b'0';
          let new_value: Option<u32> = match value.checked_mul(10) {
            None => None,
            Some(value10) => value10.checked_add(digit as u32),
          };
          value = match new_value {
            None => return Err(UrlTemplateParseError),
            Some(value) => value,
          };
          remaining = rest;
        }
        _ => break,
      }
      is_first = false;
    }
  }
  Ok((remaining, value))
}

const fn parse_resource(input: XbstrRef<'_>) -> Result<ResourceComponents<XbstrRef<'_>>, UrlTemplateParseError> {
  let mut remaining = input;
  let path_end;
  let mut has_query = false;
  let mut has_fragment = false;
  loop {
    match remaining.split_first_checked() {
      None => {
        path_end = remaining;
        remaining = XbstrRef::EMPTY;
        break;
      }
      Some((b'?', rest)) => {
        has_query = true;
        path_end = remaining;
        remaining = rest;
        break;
      }
      Some((b'#', rest)) => {
        has_fragment = true;
        path_end = remaining;
        remaining = rest;
        break;
      }
      Some((b'/', rest)) => match parse_path_segment(rest) {
        Ok((rest, _segment)) => {
          remaining = rest;
        }
        Err(e) => return Err(e),
      },
      Some(_) => {
        return Err(UrlTemplateParseError);
      }
    }
  }
  if has_query || has_fragment {
    return Err(UrlTemplateParseError);
  }
  if remaining.len() != 0 {
    return Err(UrlTemplateParseError);
  }
  let path: XbstrRef<'_> = {
    let path_len: usize = input
      .len()
      .checked_sub(path_end.len())
      .expect("path_end.len() <= input.len()");
    input.sub_slice_to_checked(path_len).expect("path_len <= input.len()")
  };
  Ok(ResourceComponents {
    path,
    query: None,
    fragment: None,
  })
}

enum PathSegment<'input> {
  Literal(XbstrRef<'input>),
  Variable(XbstrRef<'input>),
}

const fn parse_path_segment(mut input: XbstrRef<'_>) -> Result<(XbstrRef<'_>, PathSegment<'_>), UrlTemplateParseError> {
  if matches!(input.first(), Some(b'{')) {
    input = input.sub_slice_from_checked(1).expect("`input` is non-empty");
    let mut remaining = input;
    let mut var_end = XbstrRef::EMPTY;
    loop {
      match remaining.split_first_checked() {
        None => break,
        Some((b'}', rest)) => {
          var_end = remaining;
          remaining = rest;
          match rest.split_first_checked() {
            Some((b'?' | b'#' | b'/', _)) | None => {
              break;
            }
            _ => return Err(UrlTemplateParseError),
          }
        }
        Some((b'?' | b'#' | b'/', _rest)) => {
          return Err(UrlTemplateParseError);
        }
        _ => match parse_next_percent(remaining) {
          None => break,
          Some(Err(e)) => return Err(e),
          Some(Ok((rest, _))) => {
            remaining = rest;
          }
        },
      }
    }
    let var: XbstrRef<'_> = {
      let var_len: usize = input
        .len()
        .checked_sub(var_end.len())
        .expect("var_end.len() <= input.len()");
      input.sub_slice_to_checked(var_len).expect("var_len <= input.len()")
    };
    Ok((remaining, PathSegment::Variable(var)))
  } else {
    let mut remaining = input;
    let mut segment_end = XbstrRef::EMPTY;
    loop {
      match remaining.split_first_checked() {
        None => {
          break;
        }
        Some((b'?' | b'#' | b'/', _rest)) => {
          segment_end = remaining;
          break;
        }
        _ => match parse_next_percent(remaining) {
          None => break,
          Some(Err(e)) => return Err(e),
          Some(Ok((rest, _))) => {
            remaining = rest;
          }
        },
      }
    }
    let segment: XbstrRef<'_> = {
      let segment_len: usize = input
        .len()
        .checked_sub(segment_end.len())
        .expect("segment_end.len() <= input.len()");
      input
        .sub_slice_to_checked(segment_len)
        .expect("segment_len <= input.len()")
    };
    Ok((remaining, PathSegment::Literal(segment)))
  }
}

/// If `input` starts with a hex prefix, consume it and return `true`
///
/// If `input` does not start with a hex prefix, return `input` with `false`.
///
/// The hex prefix is allowed to use percent-encoding.
const fn parse_opt_percent_hex_prefix(input: XbstrRef<'_>) -> Result<(XbstrRef<'_>, bool), UrlTemplateParseError> {
  match parse_next_percent(input) {
    Some(Err(e)) => Err(e),
    Some(Ok((rest, b'0'))) => match parse_next_percent(rest) {
      Some(Err(e)) => Err(e),
      Some(Ok((rest, b'x' | b'X'))) => Ok((rest, true)),
      _ => Ok((input, false)),
    },
    _ => Ok((input, false)),
  }
}

/// Parse the next byte, automatically handling percent-decoding
const fn parse_next_percent(input: XbstrRef<'_>) -> Option<Result<(XbstrRef<'_>, u8), UrlTemplateParseError>> {
  match input.split_first_checked() {
    Some((b'%', rest)) => match rest.get() {
      &[
        high @ (b'0'..=b'9' | b'A'..=b'F' | b'a'..=b'f'),
        low @ (b'0'..=b'9' | b'A'..=b'F' | b'a'..=b'f'),
        ..,
      ] => {
        let rest = rest.sub_slice_from_checked(2).expect("2 <= rest.len()");
        match parse_hex_byte(high, low) {
          Some(byte) => Some(Ok((rest, byte))),
          None => panic!("unreachable: parsing the matched upper hex byte always succeeds"),
        }
      }
      _ => Some(Err(UrlTemplateParseError)),
    },
    Some((c, rest)) => Some(Ok((rest, c))),
    None => None,
  }
}

const fn parse_port(input: XbstrRef<'_>) -> Result<(XbstrRef<'_>, (XbstrRef<'_>, u16)), UrlTemplateParseError> {
  let mut value: u16 = 0;
  let mut remaining: XbstrRef<'_> = input;
  loop {
    match remaining.split_first_checked() {
      Some((c @ b'0'..=b'9', rest)) => {
        let digit: u8 = c - b'0';
        if value == 0 && digit == 0 {
          // deny leading zeros
          return Err(UrlTemplateParseError);
        }
        let new_value: Option<u16> = match value.checked_mul(10) {
          None => None,
          Some(value10) => value10.checked_add(digit as u16),
        };
        value = match new_value {
          None => return Err(UrlTemplateParseError),
          Some(value) => value,
        };
        remaining = rest;
      }
      None => {
        break;
      }
      _ => return Err(UrlTemplateParseError),
    }
  }
  let port_len = input
    .len()
    .checked_sub(remaining.len())
    .expect("remaining.len() <= input.len()");
  let port_str = input.sub_slice_to_checked(port_len).expect("port_len <= input.len()");
  Ok((remaining, (port_str, value)))
}

/// A specialized `HashSet<u8>` using bitmasks internally
#[derive(Default, Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct ByteSet {
  /// 8 * 32 = 256 bits
  chunks: [u8; 32],
}

impl ByteSet {
  /// Create a new empty byteset
  pub const fn new() -> Self {
    Self { chunks: [0; 32] }
  }

  /// Insert a value to the byteset
  ///
  /// The return bool indicates if the removal mutated the set:
  /// - if `true`, the value was absent before, and now present
  /// - if `false`, the value was already present in the set before
  pub const fn insert(&mut self, value: u8) -> bool {
    let (chunk_index, bit) = (value >> 3, value & 0b111);
    let old_chunk = self.chunks[chunk_index as usize];
    self.chunks[chunk_index as usize] = old_chunk | (1 << bit);
    old_chunk & (1 << bit) == 0
  }

  /// Remove a value from the byteset
  ///
  /// The return bool indicates if the removal mutated the set:
  /// - if `true`, the value was present before, and now absent
  /// - if `false`, the value was already absent from the set before
  pub const fn remove(&mut self, value: u8) -> bool {
    let (chunk_index, bit) = (value >> 3, value & 0b111);
    let old_chunk = self.chunks[chunk_index as usize];
    self.chunks[chunk_index as usize] = old_chunk & !(1 << bit);
    old_chunk & (1 << bit) != 0
  }

  /// Check if the provided value is present in the byteset
  pub const fn contains(&self, value: u8) -> bool {
    let (chunk_index, bit) = (value >> 3, value & 0b111);
    let chunk = self.chunks[chunk_index as usize];
    chunk & (1 << bit) != 0
  }

  /// Compute the complement set
  ///
  /// The complement byteset is the set containing all the missing values from
  /// the original set
  pub const fn not(mut self) -> Self {
    let mut chunk_index = 0;
    while chunk_index < self.chunks.len() {
      let chunk = self.chunks[chunk_index];
      self.chunks[chunk_index] = !chunk;
      chunk_index += 1;
    }
    self
  }

  /// Compute the union of the current set and `other`
  pub const fn union(mut self, other: Self) -> Self {
    let mut chunk_index = 0;
    while chunk_index < self.chunks.len() {
      let chunk_self = self.chunks[chunk_index];
      let chunk_other = other.chunks[chunk_index];
      self.chunks[chunk_index] = chunk_self | chunk_other;
      chunk_index += 1;
    }
    self
  }

  /// Byte set containing all ASCII bytes
  ///
  /// Ascii bytes are bytes in the inclusive range `0x00..=0x7f`.
  pub const ASCII: Self = {
    let mut set = Self::new();
    let mut byte = 0;
    while byte <= 0x7f {
      set.insert(byte);
      byte += 1;
    }
    set
  };

  /// The set containing no bytes
  pub const EMPTY: Self = Self::new();

  /// The set containing all bytes
  pub const FULL: Self = Self { chunks: [0xff; 32] };
}

/// Trait representing a set of byte values to percent-encode
trait PercentEncodeSet {
  /// The set of bytes to percent-encode
  ///
  /// - If a value is in the set, it will be percent-encoded
  /// - If a value is not in the set, it will be emitted as-is
  const SET: ByteSet;
}

/// `C0 control` percent-encode set
///
/// See <https://url.spec.whatwg.org/#c0-control-percent-encode-set>
///
/// This set contains all bytes **outside** the inclusive range `0x20..=0x7e`.
pub enum C0ControlPercentEncodeSet {}

impl PercentEncodeSet for C0ControlPercentEncodeSet {
  const SET: ByteSet = {
    let mut set = ByteSet::FULL;
    let mut byte = 0x20;
    while byte <= 0x7e {
      set.remove(byte);
      byte += 1;
    }
    set
  };
}

/// `fragment` percent-encode set
///
/// See <https://url.spec.whatwg.org/#fragment-percent-encode-set>
pub enum FragmentPercentEncodeSet {}

impl PercentEncodeSet for FragmentPercentEncodeSet {
  const SET: ByteSet = {
    let mut set = C0ControlPercentEncodeSet::SET;
    set.insert(0x20); // space
    set.insert(0x22); // quote
    set.insert(0x3c); // left angle bracket
    set.insert(0x3e); // right angle bracket
    set.insert(0x60); // grave accent / backtick
    set
  };
}

/// `query` percent-encode set
///
/// See <https://url.spec.whatwg.org/#query-percent-encode-set>
pub enum QueryPercentEncodeSet {}

impl PercentEncodeSet for QueryPercentEncodeSet {
  const SET: ByteSet = {
    let mut set = C0ControlPercentEncodeSet::SET;
    set.insert(0x20); // space
    set.insert(0x22); // quote
    set.insert(0x23); // number sign / hash / octothorp
    set.insert(0x3c); // left angle bracket
    set.insert(0x3e); // right angle bracket
    set
  };
}

/// `path` percent-encode set
///
/// See <https://url.spec.whatwg.org/#path-percent-encode-set>
pub enum PathPercentEncodeSet {}

impl PercentEncodeSet for PathPercentEncodeSet {
  const SET: ByteSet = {
    let mut set = QueryPercentEncodeSet::SET;
    set.insert(0x3f); // question mark
    set.insert(0x5e); // circumflex accent / caret
    set.insert(0x60); // grave accent / backtick
    set.insert(0x7b); // left curly brace
    set.insert(0x7d); // right curly brace
    set
  };
}

/// `userinfo` percent-encode set
///
/// See <https://url.spec.whatwg.org/#userinfo-percent-encode-set>
pub enum UserinfoPercentEncodeSet {}

impl PercentEncodeSet for UserinfoPercentEncodeSet {
  const SET: ByteSet = {
    let mut set = PathPercentEncodeSet::SET;
    set.insert(0x2f); // solidus / slash
    set.insert(0x3a); // colon
    set.insert(0x3b); // semicolon
    set.insert(0x3d); // equal sign
    set.insert(0x40); // at sign
    set.insert(0x5b); // left square bracket
    set.insert(0x5c); // reverse solidus / backslash
    set.insert(0x5d); // right square bracket
    set.insert(0x7c); // pipe
    set
  };
}

const fn parse_upper_hex_byte(high: u8, low: u8) -> Option<u8> {
  let high = match parse_upper_hex_nibble(high) {
    Some(high) => high,
    None => return None,
  };
  let low = match parse_upper_hex_nibble(low) {
    Some(low) => low,
    None => return None,
  };
  Some(high << 4 | low)
}

const fn parse_hex_byte(high: u8, low: u8) -> Option<u8> {
  let high = match parse_hex_nibble(high) {
    Some(high) => high,
    None => return None,
  };
  let low = match parse_hex_nibble(low) {
    Some(low) => low,
    None => return None,
  };
  Some(high << 4 | low)
}

const fn parse_upper_hex_nibble(c: u8) -> Option<u8> {
  match c {
    b'0'..=b'9' => Some(c - b'0'),
    b'A'..=b'F' => Some(c - b'A' + 10),
    _ => None,
  }
}

const fn parse_hex_nibble(c: u8) -> Option<u8> {
  match c {
    b'0'..=b'9' => Some(c - b'0'),
    b'A'..=b'F' => Some(c - b'A' + 10),
    b'a'..=b'f' => Some(c - b'a' + 10),
    _ => None,
  }
}

const fn byte_to_upper_hex(b: u8) -> [char; 2] {
  let high = nibble_to_upper_hex((b & 0xf0) >> 4);
  let low = nibble_to_upper_hex(b & 0x0f);
  [high, low]
}

const fn nibble_to_upper_hex(n: u8) -> char {
  match n {
    0 => '0',
    1 => '1',
    2 => '2',
    3 => '3',
    4 => '4',
    5 => '5',
    6 => '6',
    7 => '7',
    8 => '8',
    9 => '9',
    10 => 'A',
    11 => 'B',
    12 => 'C',
    13 => 'D',
    14 => 'E',
    15 => 'F',
    _ => panic!("invalid nibble value"),
  }
}

#[cfg(test)]
mod test {
  use super::*;
  use url::Url;

  #[test]
  fn authority() {
    let input = "https://demurgos:hunter2@www.eternaltwin.org:50320/some/path?foo=bar#qux";
    let url = Url::parse(input).expect("test input is valid");
    // let template = UrlTemplate::parse(input);
    assert_eq!(url.authority(), "demurgos:hunter2@www.eternaltwin.org:50320");
  }

  #[test]
  fn scheme() {
    let input = XbstrRef::new(b"https://localhost/");
    assert_eq!(
      scan_required_normalized_scheme(input),
      Ok((
        input.sub_slice_from_checked(6).expect("6 <= input.len()"),
        input.sub_slice_to_checked(5).expect("5 <= input.len()"),
      ))
    );
    assert_eq!(
      scan_required_normalized_scheme(XbstrRef::new(b"://localhost/")),
      Err(UrlTemplateParseError)
    );
    assert_eq!(
      scan_required_normalized_scheme(XbstrRef::new(b" https//localhost/")),
      Err(UrlTemplateParseError)
    );
    assert_eq!(
      scan_required_normalized_scheme(XbstrRef::new(b"!://localhost/")),
      Err(UrlTemplateParseError)
    );
    assert_eq!(
      scan_required_normalized_scheme(XbstrRef::new(b"https!://localhost/")),
      Err(UrlTemplateParseError)
    );
    assert_eq!(
      scan_required_normalized_scheme(XbstrRef::new(b"https")),
      Err(UrlTemplateParseError)
    );
  }

  #[test]
  fn template() {
    let template = UrlTemplateRecord::parse("https://demurgos:hunter2@www.eternaltwin.org:50320/some/path/{user_id}")
      .expect("test input is valid");
    // let template =
    //   UrlTemplateRecord::parse("https://demurgos:hunter2@www.eternaltwin.org:50320/some/path/{user_id}?foo=bar#qux")
    //     .expect("test input is valid");
    assert_eq!(template.scheme(), "https");
    assert_eq!(template.username(), Some("demurgos"));
    assert_eq!(template.password(), Some("hunter2"));
    assert_eq!(template.host_str(), "www.eternaltwin.org");
    assert_eq!(template.host(), Host::Domain("www.eternaltwin.org"));
    assert_eq!(template.port_str(), Some("50320"));
    assert_eq!(template.port(), Some(50320));
    assert_eq!(template.path(), "/some/path/{user_id}");
  }

  #[test]
  fn test_parse_percent_ipv4_addr() {
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"127.0.0.1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"0x7f.0.0.1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"0x7%66.0.0.1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"0x7%66.1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"127.1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"0177.1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
    assert_eq!(
      parse_percent_ipv4_addr(XbstrRef::new(b"0177%2E0X1")),
      Ok(Ipv4Addr::LOCALHOST)
    );
  }

  // todo: add a test where the domain is percent-encoded and ends with a digit
  // todo: add a test where the domain is an ipv4 with hex parts ending with a letter (127.0.0.0xFF)
  // todo: add a test where the domain is an ipv4 with a percent-encoded hex prefix

  #[test]
  fn render() {
    let template = UrlTemplateRecord::parse("https://eternaltwin.org/users/{user_id}").expect("test input is valid");
    let params: HashMap<String, String> = HashMap::from([(
      String::from("user_id"),
      String::from("9f310484-963b-446b-af69-797feec6813f"),
    )]);
    let actual: Url = template.render(&params).expect("rendering should succeed");
    let expected =
      Url::parse("https://eternaltwin.org/users/9f310484-963b-446b-af69-797feec6813f").expect("expected url is valid");
    assert_eq!(actual, expected);
  }
}
