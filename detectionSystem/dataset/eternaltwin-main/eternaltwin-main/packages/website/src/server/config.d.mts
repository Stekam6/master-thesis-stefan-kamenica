import { ForumConfig } from "@eternaltwin/core/forum/forum-config";

export interface ServerAppConfig {
  externalUri?: URL;
  isProduction: boolean;
  backendPort: number;
  internalAuthKey: Uint8Array;
  forum: ForumConfig;
}
