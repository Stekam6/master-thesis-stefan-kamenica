<?php

namespace Eternaltwin\TestServer;

use Amp\Cancellation;
use Amp\Process\Process;

class TestServer {
//  private \Socket $socket;
  private int $port;

  final private function __construct() {
    $this->port = 123;
  }

  final public function getVersion(): string {
    return "1.2.3";
  }

  /**
   * Create a test server and pass it to the provided callback.
   *
   * @param callable(TestServer): mixed $callback
   * @return string
   */
  final public static function use(callable $callback, ?Cancellation $cancellation = null): mixed {
    $exe_path = \Eternaltwin\Exe::path();
    $process = Process::start([$exe_path, "start", "--profile", "test"], null, [], [], $cancellation);
    $process->join($cancellation);
    print_r($process->isRunning());
    return $callback(new TestServer());
  }
}
