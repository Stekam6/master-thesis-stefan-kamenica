import {$Url} from "@eternaltwin/core/core/url";
import {CaseStyle} from "kryo";
import {LiteralType} from "kryo/literal";
import {RecordIoType, RecordType} from "kryo/record";
import {$Ucs2String} from "kryo/ucs2-string";

import {$ServerEventType, ServerEventType} from "./event-type.mjs";

export interface Version {
  eternaltwin: string;
}

export const $Version: RecordIoType<Version> = new RecordType<Version>({
  properties: {
    eternaltwin: {type: $Ucs2String},
  },
  changeCase: CaseStyle.SnakeCase,
});

export interface StartEvent {
  event: ServerEventType.Start;
  exe: URL;
  version: Version;
}

export const $StartEvent: RecordIoType<StartEvent> = new RecordType<StartEvent>({
  properties: {
    event: {type: new LiteralType({type: $ServerEventType, value: ServerEventType.Start})},
    exe: {type: $Url},
    version: {type: $Version},
  },
  changeCase: CaseStyle.SnakeCase,
});
