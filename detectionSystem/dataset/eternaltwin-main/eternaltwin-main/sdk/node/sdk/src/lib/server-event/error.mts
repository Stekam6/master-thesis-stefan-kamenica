import {CaseStyle} from "kryo";
import {LiteralType} from "kryo/literal";
import {RecordIoType, RecordType} from "kryo/record";

import {$ServerEventType, ServerEventType} from "./event-type.mjs";

export interface ErrorEvent {
  event: ServerEventType.Error;
}

export const $ErrorEvent: RecordIoType<ErrorEvent> = new RecordType<ErrorEvent>({
  properties: {
    event: {type: new LiteralType({type: $ServerEventType, value: ServerEventType.Error})},
  },
  changeCase: CaseStyle.SnakeCase,
});
