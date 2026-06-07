import { Inject, Injectable, TransferState } from "@angular/core";
import { $Config, Config } from "@eternaltwin/core/config/config";
import { ForumConfig } from "@eternaltwin/core/forum/forum-config";
import { JSON_WRITER } from "kryo-json/json-writer";

import { CONFIG } from "../../server/tokens.mjs";
import { ConfigService } from "./config.service.mjs";
import { CONFIG_KEY } from "./state-keys.mjs";

@Injectable({providedIn: "root"})
export class ServerConfigService extends ConfigService {
  readonly #config: Config;

  constructor(@Inject(CONFIG) config: Config, transferState: TransferState) {
    super();
    const rawConfig = $Config.write(JSON_WRITER, config);
    transferState.set(CONFIG_KEY, rawConfig);
    this.#config = config;
  }

  forum(): ForumConfig {
    return this.#config.forum;
  }
}
