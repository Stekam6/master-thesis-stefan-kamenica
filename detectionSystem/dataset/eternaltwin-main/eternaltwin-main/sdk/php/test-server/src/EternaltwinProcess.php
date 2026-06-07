<?php

namespace Eternaltwin\TestServer;

class EternaltwinProcess {
//  private \Socket $socket;
  private int $port;

  final private function __construct() {
    $this->port = 123;
  }

  final public function getVersion(): string {
    return "1.2.3";
  }

  final public static function start(): string {
    return $callback(new TestServer());
  }
}
