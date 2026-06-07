import * as assert from "node:assert/strict";

import {RawUserCredentials} from "@eternaltwin/core/auth/raw-user-credentials";
import {RfcOauthAccessTokenKey} from "@eternaltwin/core/oauth/rfc-oauth-access-token-key";
import {Axios, AxiosResponse, AxiosResponseHeaders, RawAxiosResponseHeaders} from "axios";
import {readOrThrow} from "kryo";
import {JSON_READER} from "kryo-json/json-reader";
import {JSON_VALUE_WRITER} from "kryo-json/json-value-writer";
import {SEARCH_PARAMS_WRITER} from "kryo-search-params/search-params-writer";
import {firstValueFrom as rxFirstValueFrom, from as rxFrom, Observable} from "rxjs";
import {catchError as rxCatchError, map as rxMap} from "rxjs/operators";
import superagent from "superagent";
import urlJoin from "url-join";

import * as createSession from "./command/create-session.mjs";
import {HttpHandler, HttpMethod, RequestOptions, RichResponse} from "./http-handler.mjs";
import * as getAuthSelf from "./query/get-auth-self.mjs";
import * as getClock from "./query/get-clock.mjs";
import * as getUserById from "./query/get-user-by-id.mjs";
import {RequestType} from "./request-type.mjs";

export {RichResponse};
export {createSession, getAuthSelf, getClock, getUserById};

export type Agent = superagent.SuperAgent<superagent.SuperAgentRequest>;

export type Auth = RfcOauthAccessTokenKey | RawUserCredentials;

export interface Request {
  readonly type: RequestType,
}

export interface RequestToResponse {
  readonly [getClock.TYPE]: getClock.Response;
  readonly [getAuthSelf.TYPE]: getAuthSelf.Response;
  readonly [getUserById.TYPE]: getUserById.Response;
}

export interface RawGetRequest {
  method: "get",
  uri: URL,
  headers?: HeaderMap,
}

export type RawRequest = RawGetRequest;

export interface RawResponse {
  status: number,
  headers: HeaderMap,
}

export class HeaderMap {
  readonly #headers: Map<string, string[]>;

  public constructor() {
    this.#headers = new Map();
  }

  public append(headerName: string, value: string): void {
    const normalizedName = normalizeHeaderName(headerName);
    let values: string[] | undefined = this.#headers.get(normalizedName);
    if (values === undefined) {
      values = [];
      this.#headers.set(normalizedName, values);
    }
    values.push(value);
  }

  public getFirst(headerName: string): string | undefined {
    return this.#headers.get(normalizeHeaderName(headerName))?.[0];
  }

  public getAll(headerName: string): string[] {
    return [...(this.#headers.get(normalizeHeaderName(headerName)) ?? [])];
  }

  public intoRecord(): Record<string, string[]> {
    const record: Record<string, string[]> = Object.create(null);
    for (const [name, values] of this.#headers) {
      record[name] = [...values];
    }
    return record;
  }
}

export function normalizeHeaderName(headerName: string): string {
  assert.match(headerName, /^[a-z][-a-z0-9]*$/i, "invalid header name");
  return headerName.toLowerCase();
}

function extractData<T>(richRes: RichResponse<T>): T {
  return richRes.data;
}

export class EternaltwinNodeClient {
  readonly #httpHandler: HttpHandler;

  /**
   * Base URI of the Eternaltwin server.
   *
   * Example: `https://eternaltwin.org/`, `http://localhost:50320/`.
   */
  readonly baseUri: URL;

  public constructor(apiBase: URL) {
    this.baseUri = new URL(apiBase.toString());
    const agent = new Axios({});
    this.#httpHandler = EternaltwinNodeClient.#makeHttpHandler(agent, apiBase);
  }

  public createSession(cmd: Omit<createSession.Request, "type">): Promise<createSession.Response> {
    return rxFirstValueFrom(createSession.handle(this.#httpHandler, {
      ...cmd,
      type: RequestType.CreateSession
    }).pipe(rxMap(extractData)));
  }

  public richCreateSession(cmd: Omit<createSession.Request, "type">): Promise<RichResponse<createSession.Response>> {
    return rxFirstValueFrom(createSession.handle(this.#httpHandler, {...cmd, type: RequestType.CreateSession}));
  }

  public getAuthSelf(query: Omit<getAuthSelf.Request, "type">): Promise<getAuthSelf.Response> {
    return rxFirstValueFrom(getAuthSelf.handle(this.#httpHandler, {
      ...query,
      type: RequestType.GetAuthSelf
    }).pipe(rxMap(extractData)));
  }

  public getUserById(query: Omit<getUserById.Request, "type">): Promise<getUserById.Response> {
    return rxFirstValueFrom(getUserById.handle(this.#httpHandler, {
      ...query,
      type: RequestType.GetUserById
    }).pipe(rxMap(extractData)));
  }

  public rawRequest(request: RawRequest): Promise<RawResponse> {
    return rxFirstValueFrom(this.rawRequest$(request));
  }

  public rawRequest$(request: RawRequest): Observable<RawResponse> {
    const agent = new Axios({});

    const req = agent.request({
      method: request.method,
      url: request.uri.toString(),
      headers: request.headers?.intoRecord(),
      responseType: "arraybuffer",
      maxRedirects: 0,
    });

    return rxFrom(req).pipe(
      rxMap((res: AxiosResponse): RawResponse => {
        const headers = new HeaderMap();
        for (const [headerName, headerValue] of Object.entries(res.headers)) {
          assert.ok(typeof headerName === "string");
          assert.ok(typeof headerValue === "string");
          headers.append(headerName, headerValue);
        }
        return {
          status: res.status,
          headers,
        };
      }));
  }

  static #makeHttpHandler(agent: Axios, apiBase: URL): HttpHandler {
    return <Query, Req, Res>(method: HttpMethod, route: readonly string[], options: RequestOptions<Query, Req, Res>): Observable<RichResponse<Res>> => {
      const uri = resolveRoute(apiBase, ["api", "v1", ...route]);
      const rawReq: object | undefined = options.reqType !== undefined ? options.reqType.write(JSON_VALUE_WRITER, options.req) : undefined;
      const rawQuery: string | undefined = options.queryType !== undefined ? options.queryType.write(SEARCH_PARAMS_WRITER, options.query) : undefined;
      const resType = options.resType;

      if (rawQuery !== undefined) {
        uri.search = rawQuery;
      }

      const axiosOptions = {
        method,
        url: uri.toString(),
        headers: {
          "content-type": "application/json",
          "Authorization": options.auth !== undefined ? authorizationHeader(options.auth) : undefined,
        },
        data: rawReq !== undefined ? JSON.stringify(rawReq) : undefined,
        responseType: "json" as const,
      };

      // console.log(axiosOptions);

      const req = agent.request(axiosOptions);

      return rxFrom(req).pipe(
        rxCatchError((err) => {
          console.error(err);
          throw err;
        }),
        rxMap((res: AxiosResponse): RichResponse<Res> => {
          const resRaw: unknown = res.data;
          let resObj: Res;
          try {
            resObj = readOrThrow(resType, JSON_READER, resRaw);
          } catch (err) {
            throw new Error(`failed to read server reply: ${JSON.stringify(resRaw)}: ${err}`);
          }
          let meta = axiosToHeaderMap(res.headers);
          return {data: resObj, meta};
        }));
    };
  }
}

type ApiResponseAxiosHeaders = RawAxiosResponseHeaders | AxiosResponseHeaders;

function axiosToHeaderMap(raw: ApiResponseAxiosHeaders): HeaderMap {
  const result = new HeaderMap();
  for (const [key, value] of Object.entries(raw)) {
    if (typeof value === "string") {
      result.append(key, value);
    } else if (Array.isArray(value)) {
      for (const item of value) {
        if (typeof item === "string") {
          result.append(key, item);
        } else {
          throw new Error("unexpected response header type: " + String(item));
        }
      }
    } else {
      throw new Error("unexpected response header type: " + String(value));
    }
  }
  return result;
}

function resolveRoute(base: URL, route: readonly string[]): URL {
  return new URL(urlJoin(base.toString(), route.map(encodeURIComponent).join("/")));
}

export function authorizationHeader(auth: Auth) {
  if (typeof auth === "string") {
    return `Bearer ${auth}`;
  } else if (auth !== null && typeof auth === "object") {
    const credentialsPrefix: Buffer = Buffer.from(`${auth.login}:`);
    const credentials: Buffer = Buffer.concat([credentialsPrefix, auth.password]);
    const token: string = credentials.toString("base64");
    return `Basic ${token}`;
  } else {
    throw new Error("invalid auth option");
  }
}
