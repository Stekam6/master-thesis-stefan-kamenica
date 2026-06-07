import {CaseStyle} from "kryo";
import {$Any} from "kryo/any";
import {LiteralType} from "kryo/literal";
import {RecordIoType, RecordType} from "kryo/record";

import {$ServerEventType, ServerEventType} from "./event-type.mjs";

export interface ListenEvent {
  event: ServerEventType.Listen;
  anyAttributes: unknown;
}

export const $ListenEvent: RecordIoType<ListenEvent> = new RecordType<ListenEvent>({
  properties: {
    event: {type: new LiteralType({type: $ServerEventType, value: ServerEventType.Listen})},
    anyAttributes: {type: $Any},
  },
  changeCase: CaseStyle.SnakeCase,
});
