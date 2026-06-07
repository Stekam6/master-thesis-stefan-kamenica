import {AuthMethod} from "@eternaltwin/core/auth/auth-method";
import {$CreateSessionQuery} from "@eternaltwin/core/auth/create-session-query";
import {$RawUserCredentials} from "@eternaltwin/core/auth/raw-user-credentials";
import {RawUserLogin} from "@eternaltwin/core/auth/raw-user-login";
import {Password} from "@eternaltwin/core/password/password";
import {$User, User} from "@eternaltwin/core/user/user";
import {Observable} from "rxjs";

import {HttpHandler, RichResponse} from "../http-handler.mjs";
import {RequestType} from "../request-type.mjs";

export const TYPE: RequestType.CreateSession = RequestType.CreateSession as const;

export interface Request {
  readonly type: typeof TYPE;
  readonly login: RawUserLogin;
  readonly password: Password;
}

export type Response = User;

export function handle(handler: HttpHandler, cmd: Request): Observable<RichResponse<User>> {
  return handler("put", ["auth", "self"], {
    query: {
      method: AuthMethod.Etwin,
    },
    queryType: $CreateSessionQuery,
    req: {
      login: cmd.login,
      password: cmd.password,
    },
    reqType: $RawUserCredentials,
    resType: $User,
  });
}
