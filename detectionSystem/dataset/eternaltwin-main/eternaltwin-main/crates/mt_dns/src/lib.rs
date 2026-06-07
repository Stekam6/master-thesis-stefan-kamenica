use eternaltwin_core::dinorpg::DinorpgServer;
pub use eternaltwin_core::dns::DnsResolver;
use eternaltwin_core::hammerfest::HammerfestServer;
use std::net::{Ipv4Addr, Ipv6Addr};

mod dead;
mod live;

pub struct SystemDnsResolver;

impl DnsResolver<str> for SystemDnsResolver {
  fn resolve4(&self, _domain: &str) -> Option<Ipv4Addr> {
    None
  }

  fn resolve6(&self, _domain: &str) -> Option<Ipv6Addr> {
    None
  }
}

impl DnsResolver<HammerfestServer> for SystemDnsResolver {
  fn resolve4(&self, _domain: &HammerfestServer) -> Option<Ipv4Addr> {
    None
  }

  fn resolve6(&self, _domain: &HammerfestServer) -> Option<Ipv6Addr> {
    None
  }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash)]
pub struct MtDnsResolver;

impl DnsResolver<str> for MtDnsResolver {
  fn resolve4(&self, domain: &str) -> Option<Ipv4Addr> {
    dead::DnsClient
      .resolve4(domain)
      .or_else(|| live::DnsClient.resolve4(domain))
  }

  fn resolve6(&self, domain: &str) -> Option<Ipv6Addr> {
    dead::DnsClient
      .resolve6(domain)
      .or_else(|| live::DnsClient.resolve6(domain))
  }
}

impl DnsResolver<HammerfestServer> for MtDnsResolver {
  fn resolve4(&self, domain: &HammerfestServer) -> Option<Ipv4Addr> {
    dead::DnsClient
      .resolve4(domain)
      .or_else(|| live::DnsClient.resolve4(domain))
  }

  fn resolve6(&self, domain: &HammerfestServer) -> Option<Ipv6Addr> {
    dead::DnsClient
      .resolve6(domain)
      .or_else(|| live::DnsClient.resolve6(domain))
  }
}

impl DnsResolver<DinorpgServer> for MtDnsResolver {
  fn resolve4(&self, domain: &DinorpgServer) -> Option<Ipv4Addr> {
    dead::DnsClient
      .resolve4(domain)
      .or_else(|| live::DnsClient.resolve4(domain))
  }

  fn resolve6(&self, domain: &DinorpgServer) -> Option<Ipv6Addr> {
    dead::DnsClient
      .resolve6(domain)
      .or_else(|| live::DnsClient.resolve6(domain))
  }
}
