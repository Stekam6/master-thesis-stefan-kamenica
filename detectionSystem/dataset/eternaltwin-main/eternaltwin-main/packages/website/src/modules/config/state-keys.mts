import { makeStateKey, StateKey } from "@angular/core";

export type RawConfig = unknown;

export const CONFIG_KEY: StateKey<RawConfig | undefined> = makeStateKey("config");
