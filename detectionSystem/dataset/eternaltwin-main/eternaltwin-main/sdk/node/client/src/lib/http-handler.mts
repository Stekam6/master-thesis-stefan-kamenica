import {IoType} from "kryo";
import {Observable} from "rxjs";

import {Auth, HeaderMap} from "./index.mjs";

export interface SimpleRequestOptions<Res> {
  auth?: Auth;
  queryType?: undefined,
  query?: undefined,
  reqType?: undefined,
  req?: undefined,
  resType: IoType<Res>,
}

export interface QueryRequestOptions<Query, Res> {
  auth?: Auth;
  queryType: IoType<Query>,
  query: Query,
  reqType?: undefined,
  req?: undefined,
  resType: IoType<Res>,
}

export interface BodyRequestOptions<Req, Res> {
  auth?: Auth;
  queryType?: undefined,
  query?: undefined,
  reqType: IoType<Req>,
  req: Req,
  resType: IoType<Res>,
}

export interface CompleteRequestOptions<Query, Req, Res> {
  auth?: Auth;
  queryType: IoType<Query>,
  query: Query,
  reqType: IoType<Req>,
  req: Req,
  resType: IoType<Res>,
}

export type RequestOptions<Query, Req, Res> =
  SimpleRequestOptions<Res>
  | QueryRequestOptions<Query, Res>
  | BodyRequestOptions<Req, Res>
  | CompleteRequestOptions<Query, Req, Res>;

export type HttpMethod = "get" | "post" | "put";

export interface RichResponse<Res> {
  data: Res,
  meta: HeaderMap,
}

export type HttpHandler = <Query, Req, Res>(method: HttpMethod, route: readonly string[], options: RequestOptions<Query, Req, Res>) => Observable<RichResponse<Res>>;
