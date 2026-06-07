import { TsEnumType } from "kryo/ts-enum";

export enum ServerEventType {
  Config,
  Error,
  Listen,
  Start,
}

export const $ServerEventType: TsEnumType<ServerEventType> = new TsEnumType<ServerEventType>({
  enum: ServerEventType,
});
