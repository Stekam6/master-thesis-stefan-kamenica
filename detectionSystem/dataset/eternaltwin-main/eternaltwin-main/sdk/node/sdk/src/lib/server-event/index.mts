import {TaggedUnionType} from "kryo/tagged-union";

import {$ConfigEvent, ConfigEvent} from "./config.mjs";
import {$ErrorEvent, ErrorEvent} from "./error.mjs";
import {$ListenEvent, ListenEvent} from "./listen.mjs";
import {$StartEvent, StartEvent} from "./start.mjs";

export type ServerEvent =
  ConfigEvent
  | ErrorEvent
  | ListenEvent
  | StartEvent
  ;

export const $ServerEvent: TaggedUnionType<ServerEvent> = new TaggedUnionType<ServerEvent>({
  variants: [$ConfigEvent, $ErrorEvent, $ListenEvent, $StartEvent],
  tag: "event",
});
