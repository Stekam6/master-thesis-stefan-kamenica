import {CaseStyle} from "kryo";
import {LiteralType} from "kryo/literal";
import {RecordIoType, RecordType} from "kryo/record";

import {$ServerEventType, ServerEventType} from "./event-type.mjs";

export interface ConfigEvent {
  event: ServerEventType.Config;
}

export const $ConfigEvent: RecordIoType<ConfigEvent> = new RecordType<ConfigEvent>({
  properties: {
    event: {type: new LiteralType({type: $ServerEventType, value: ServerEventType.Config})},
  },
  changeCase: CaseStyle.SnakeCase,
});
