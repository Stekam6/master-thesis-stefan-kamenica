<?php declare(strict_types=1);


use Eternaltwin\TestServer\TestServer;
use PHPUnit\Framework\TestCase;

final class TestServerTest extends TestCase {
  public function testGetVersion(): void {
    TestServer::use(function($server) {
      print_r($server->getVersion());
    });
  }
}
