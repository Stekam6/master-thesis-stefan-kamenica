import {$RegisterWithUsernameOptions} from "@eternaltwin/core/auth/register-with-username-options";
import {$User, User} from "@eternaltwin/core/user/user";
import {Observable} from "rxjs";

import {HttpHandler, RichResponse} from "../http-handler.mjs";
import {RequestType} from "../request-type.mjs";

export const TYPE: RequestType.CreateUser = RequestType.CreateUser as const;

export interface Request {
  readonly type: typeof TYPE;
  readonly username: string;
  readonly password: Uint8Array;
  readonly displayName: string;
}

export type Response = User;

export function handle(handler: HttpHandler, cmd: Request): Observable<RichResponse<User>> {
  return handler("post", ["users"], {
    req: {
      username: cmd.username,
      password: cmd.password,
      displayName: cmd.displayName
    },
    reqType: $RegisterWithUsernameOptions,
    resType: $User,
  });
}
