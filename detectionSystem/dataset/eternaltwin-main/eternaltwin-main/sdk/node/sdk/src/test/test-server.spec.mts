import * as assert from "node:assert/strict";
import {describe, test} from "node:test";

import {EternaltwinNodeClient} from "@eternaltwin/client-node";
import {AccessTokenAuthContext} from "@eternaltwin/core/auth/access-token-auth-context";
import {AuthContext} from "@eternaltwin/core/auth/auth-context";
import {AuthScope} from "@eternaltwin/core/auth/auth-scope";
import {AuthType} from "@eternaltwin/core/auth/auth-type";
import {VirtualClock} from "@eternaltwin/core/clock/virtual";
import {ObjectType} from "@eternaltwin/core/core/object-type";
import {OauthAccessToken} from "@eternaltwin/core/oauth/oauth-access-token";
import {RfcOauthAccessTokenKey} from "@eternaltwin/core/oauth/rfc-oauth-access-token-key";
import {ShortOauthClient} from "@eternaltwin/core/oauth/short-oauth-client";
import {ShortUser} from "@eternaltwin/core/user/short-user";
import {User} from "@eternaltwin/core/user/user";
import {getExecutableUri} from "@eternaltwin/exe";
import {CaseStyle} from "kryo";
import {LiteralType} from "kryo/literal";
import {RecordIoType, RecordType} from "kryo/record";
import {TsEnumType} from "kryo/ts-enum";
import {$Ucs2String} from "kryo/ucs2-string";

import {AppAgent, OauthRouter} from "../lib/app-agent.mjs";
import {EternaltwinServer, Sdk} from "../lib/index.mjs";
import {UserAgent} from "../lib/user-agent.mjs";

enum OauthActionType {
  Login,
  PostMessage,
}

export const $OauthActionType: TsEnumType<OauthActionType> = new TsEnumType<OauthActionType>({
  enum: OauthActionType,
});

interface LoginOauthAction {
  action: OauthActionType.Login;
}

export const $LoginOauthAction: RecordIoType<LoginOauthAction> = new RecordType<LoginOauthAction>({
  properties: {
    action: {type: new LiteralType({type: $OauthActionType, value: OauthActionType.Login})},
  },
  changeCase: CaseStyle.SnakeCase,
});

interface PostMessageOauthAction {
  action: OauthActionType.PostMessage;
  message: string;
}

export const $PostMessageOauthAction: RecordIoType<PostMessageOauthAction> = new RecordType<PostMessageOauthAction>({
  properties: {
    action: {type: new LiteralType({type: $OauthActionType, value: OauthActionType.PostMessage})},
    message: {type: $Ucs2String},
  },
  changeCase: CaseStyle.SnakeCase,
});

type OauthAction = LoginOauthAction | PostMessageOauthAction;


describe("testServer", function () {
  test("invalid token is guest", async function () {
    const exe: URL = await getExecutableUri();
    const sdk: Sdk = await Sdk.fromExe(exe);
    await using server: EternaltwinServer = await sdk.startServer({profile: "test"});
    const backendUri: URL | null = server.getUri();
    if (backendUri === null) {
      throw new Error("failed to retrieve backend URI");
    }
    const client = new EternaltwinNodeClient(backendUri);
    const token: RfcOauthAccessTokenKey = "invalidtoken";
    const actual: AuthContext = await client.getAuthSelf({auth: token});
    const expected: AuthContext = Object.assign(
      Object.create(null),
      {
        type: AuthType.Guest,
        scope: AuthScope.Default,
      }
    );
    assert.deepStrictEqual(actual, expected);
  });

  test("get user as oauth app", async function () {
    const exe: URL = await getExecutableUri();
    const sdk: Sdk = await Sdk.fromExe(exe);
    await using server: EternaltwinServer = await sdk.startServer({profile: "test"});
    const backendUri: URL | null = server.getUri();
    if (backendUri === null) {
      throw new Error("failed to retrieve backend URI");
    }
    const client = new EternaltwinNodeClient(backendUri);
    const clock = new VirtualClock(new Date(2020, 1, 1, 0, 0, 0));

    const oauthRouter: OauthRouter<OauthAction, null, [OauthAccessToken, OauthAction]> = OauthRouter.builder("action")
      .addAction<LoginOauthAction, null, [OauthAccessToken, OauthAction]>($LoginOauthAction as (RecordIoType<LoginOauthAction> & {
        properties: Record<"action", { type: LiteralType<OauthActionType> }>
      }), async (accessToken: OauthAccessToken, action: LoginOauthAction, _cx: null): Promise<[OauthAccessToken, OauthAction]> => {
        return [accessToken, action];
      })
      .addAction<PostMessageOauthAction, null, [OauthAccessToken, OauthAction]>($PostMessageOauthAction as (RecordIoType<PostMessageOauthAction> & {
        properties: Record<"action", { type: LiteralType<OauthActionType> }>
      }), async (accessToken: OauthAccessToken, action: PostMessageOauthAction, _cx: null): Promise<[OauthAccessToken, OauthAction]> => {
        return [accessToken, action];
      })
      .build();

    const app = new AppAgent(client, oauthRouter, {
      clock,
      clientId: "alpha_dev@clients",
      clientSecret: "dev",
      oauthCallbackEndpoint: new URL("http://alpha.localhost/oauth/callback"),
      oauthSigningSecret: Buffer.from("dev"),
    });
    const user = new UserAgent(client);

    // Step 1: the user arrives to the app without a session, generate a
    // redirect URL for authentication.
    const onAuthorizationAction: LoginOauthAction = Object.assign(Object.create(null), {action: OauthActionType.Login});
    const authRequest: URL = await app.createAuthorizationRequest(["base"], onAuthorizationAction);

    // Step 2: the app instructs the user to fulfil the auth request with the authorization server.
    const guestAuthRedirect = await user.getOauthAuthorizationGrant(authRequest);
    assert.strictEqual(guestAuthRedirect.pathname, "/login");

    // Step 3: the user must authenticate first
    const sessionUser: User = await user.createSessionWithCredentials({
      login: "alice",
      password: Buffer.from("aaaaaaaaaa")
    });

    assert.deepStrictEqual(sessionUser.id, "7a6d6b95-510b-44c2-b4e5-9c367e94ab71");

    // Step 4: fulfil the auth request, this time with a valid session
    const authenticatedAuthRedirect = await user.getOauthAuthorizationGrant(authRequest);
    const authorizationGrantSearch = authenticatedAuthRedirect.searchParams;
    {
      const expected = new URL("http://alpha.localhost/oauth/callback",);
      for (const [key, value] of authorizationGrantSearch.entries()) {
        expected.searchParams.append(key, value);
      }
      assert.strictEqual(authenticatedAuthRedirect.toString(), expected.toString());
    }

    // Step 5: the app receives the auth code and exchanges it for an access token
    // we defined simple action handlers that return the arguments received so they
    // are available for the test.
    const [accessToken, actualOnAuthorizationAction]: [OauthAccessToken, OauthAction] = await app.onOauthCallback(authorizationGrantSearch, null);
    assert.deepStrictEqual(actualOnAuthorizationAction, onAuthorizationAction);

    // Step 6: the app uses the access token to get the user's info
    const actualAuth: AuthContext = await client.getAuthSelf({auth: accessToken.accessToken});

    const expectedAuth: AccessTokenAuthContext = Object.assign(
      Object.create(null),
      {
        type: AuthType.AccessToken,
        scope: AuthScope.Default,
        client: Object.assign(Object.create(null), {
          type: ObjectType.OauthClient,
          id: "e1484871-29a7-41b1-8c3f-0aa334be1c40",
          displayName: "alpha",
          key: "alpha_dev@clients",
        } satisfies ShortOauthClient),
        user: Object.assign(Object.create(null), {
          type: ObjectType.User,
          id: "7a6d6b95-510b-44c2-b4e5-9c367e94ab71",
          displayName: Object.assign(Object.create(null), {
            current: Object.assign(Object.create(null), {
              value: "Alice",
            })
          }),
        } satisfies ShortUser),
      } satisfies AccessTokenAuthContext
    );
    assert.deepStrictEqual(actualAuth, expectedAuth);
  });
});
