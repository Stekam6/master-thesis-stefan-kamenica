import * as assert from "node:assert/strict";
import {describe, test} from "node:test";

import { RequestType } from "../lib/request-type.mjs";

describe("tmpTest", function () {
  test("tmpTest", async function () {
    assert.deepStrictEqual(RequestType.GetAuthSelf, 2);
  });
});
