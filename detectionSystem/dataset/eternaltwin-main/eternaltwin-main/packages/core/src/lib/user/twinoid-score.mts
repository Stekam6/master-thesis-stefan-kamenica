import {CaseStyle} from "kryo";
import {$Any} from "kryo/any";
import {ArrayType} from "kryo/array";
import {RecordIoType, RecordType} from "kryo/record";

export interface TwinoidSiteDescriptionByLang {
  locale: string;
  description: string;
}

export interface TwinoidSite {
  type: "TwinoidSite";
  id: number;
  lang: TwinoidSiteDescriptionByLang[];
  name: string;
  activeLocale?: string;
  activeDescription?: string;
}

export interface TwinoidScore {
  site: TwinoidSite;
  points: number;
}

export const $TwinoidSiteDescriptionByLang: RecordIoType<TwinoidSiteDescriptionByLang> = new RecordType<TwinoidSiteDescriptionByLang>({
  properties: {
    locale: {type: $Any},
    description: {type: $Any},
  },
  changeCase: CaseStyle.CamelCase,
});

export const $TwinoidSite: RecordIoType<TwinoidSite> = new RecordType<TwinoidSite>({
  properties: {
    type: {type: $Any},
    id: {type: $Any},
    lang: {type: new ArrayType<TwinoidSiteDescriptionByLang>({itemType: $TwinoidSiteDescriptionByLang, maxLength: Infinity})},
    name: {type: $Any},
    activeLocale: {type: $Any, optional: true},
    activeDescription: {type: $Any, optional: true},
  },
  changeCase: CaseStyle.CamelCase,
});

export const $TwinoidScore: RecordIoType<TwinoidScore> = new RecordType<TwinoidScore>({
  properties: {
    site: {type: $TwinoidSite},
    points: {type: $Any},
  },
  changeCase: CaseStyle.CamelCase,
});

export const $TwinoidScores = new ArrayType<TwinoidScore>({
  itemType: $TwinoidScore,
  maxLength: Infinity,
});



