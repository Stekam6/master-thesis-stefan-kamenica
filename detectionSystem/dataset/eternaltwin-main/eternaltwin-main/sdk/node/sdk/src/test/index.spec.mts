import * as assert from "node:assert/strict";
import {describe, test} from "node:test";

import {getExecutableUri} from "@eternaltwin/exe";

import {Sdk} from "../lib/index.mjs";

describe("findExe", function () {
  test("finds the local dev exe", async function () {
    const exe = await getExecutableUri();
    const sdk = await Sdk.fromExe(exe);
    const actual = await sdk.getVersion();
    const expected = "0.16.4";
    assert.strictEqual(actual, expected);
  });
});
