alter table sessions
  add column "period" period_lower null,
  add column "creation_ip" inet null,
  add constraint session__ipv6_check check (family("creation_ip") = 6);

update sessions
    set period = period(ctime, ctime + interval '30days');

alter table sessions
  alter column "period" set not null;
