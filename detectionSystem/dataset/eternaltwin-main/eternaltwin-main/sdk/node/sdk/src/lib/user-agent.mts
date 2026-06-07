import {createSession, EternaltwinNodeClient, HeaderMap, RawResponse, RichResponse} from "@eternaltwin/client-node";
import {User} from "@eternaltwin/core/user/user";
import {CookieAccessInfo, CookieJar} from "cookiejar";

export interface CreateEternaltwinSessionResponse {
  readonly user: User;
}

/**
 * Stateful client intended for apps.
 */
export class UserAgent {
  readonly #client: EternaltwinNodeClient;
  readonly #cookieJar: CookieJar;

  public constructor(client: EternaltwinNodeClient) {
    this.#cookieJar = new CookieJar();
    this.#client = client;
  }

  /**
   * Try to acquire an Oauth grant for the current user that fulfils `request`
   *
   * `request` is usually created by an application server and sent to the user
   * as a redirection `Location` header. The user is expected to follow this
   * request and execute it on the authorization server, and then send back the
   * received grant to the application server.
   *
   * @param request Authorization request from the application server.
   * @returns OAuth code grant, encoded as a URI ready to be sent to the application server.
   */
  public async getOauthAuthorizationGrant(
    request: URL,
  ): Promise<URL> {
    const headers = new HeaderMap();
    for (const cookie of this.#cookieJar.getCookies(new CookieAccessInfo(getCookieDomain(request), request.pathname))) {
      headers.append("cookie", cookie.toString());
    }
    const response: RawResponse = await this.#client.rawRequest({
      method: "get",
      uri: request,
      headers,
    });

    // if (request.payload.hostname !== this.#apiBase.hostname) {
    //   throw new Error("Invalid hostname");
    // }
    // const headers = {
    //   cookie: req.session
    // };
    // const res: AxiosResponse = await this.#agent.request({
    //   method: "get",
    //   url: req.payload.toString(),
    //   headers,
    //   maxRedirects: 0,
    // });
    if (response.status !== 303) {
      throw new Error(`expected status 303 ("See Other"), got ${response.status}`);
    }
    const redirectUri: string | undefined = response.headers.getFirst("location");
    if (redirectUri === undefined) {
      throw new Error("missing `location` header");
    }

    setCookies(this.#cookieJar, response, request);

    // const session: Cookie | undefined = jar.getCookie("sid", new CookieAccessInfo(req.payload.host));
    const oauthReturn = new URL(redirectUri, request);
    return oauthReturn;
  }


  public async createSessionWithCredentials(
    cmd: Omit<createSession.Request, "type">
  ): Promise<createSession.Response> {
    const headers = new HeaderMap();
    for (const cookie of this.#cookieJar.getCookies(new CookieAccessInfo(getCookieDomain(this.#client.baseUri)))) {
      headers.append("cookie", cookie.toString());
    }
    const response: RichResponse<createSession.Response> = await this.#client.richCreateSession(cmd);
    for (const cookie of response.meta.getAll("set-cookie")) {
      this.#cookieJar.setCookie(cookie, getCookieDomain(this.#client.baseUri));
    }
    return response.data;
  }
}

function setCookies(jar: CookieJar, res: RawResponse, url: URL): void {
  const cookies = res.headers.getAll("set-cookie");
  if (Array.isArray(cookies)) {
    jar.setCookies(cookies, getCookieDomain(url), url.pathname);
  }
}

function getCookieDomain(url: URL): string {
  // todo: use public suffix list, remove port, etc.
  return url.host;
}
