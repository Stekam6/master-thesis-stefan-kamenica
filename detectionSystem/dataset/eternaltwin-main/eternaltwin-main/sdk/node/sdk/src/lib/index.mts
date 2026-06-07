import {ChildProcess, spawn} from "node:child_process";
import {fileURLToPath} from "node:url";

import {firstValueFrom, from as rxFrom, NEVER, Observable} from "rxjs";
import {filter} from "rxjs/operators";

import {execAsync, readLines, readUtf8} from "./process-utils.mjs";
import {JSON_VALUE_READER} from "kryo-json/json-value-reader";
import {$ServerEvent, ServerEvent} from "./server-event/index.mjs";
import {readOrThrow} from "kryo";
import {ServerEventType} from "./server-event/event-type.mjs";
import {ListenEvent} from "./server-event/listen.mjs";
import {ErrorEvent} from "./server-event/error.mjs";
import {Config} from "@eternaltwin/core/config/config";

export class Sdk {
  #exe: URL;
  #version: string;

  private constructor(exe: URL, version: string) {
    this.#exe = exe;
    this.#version = version;
  }

  public async startServer(options?: Readonly<EternaltwinServerOptions>): Promise<EternaltwinServer> {
    return EternaltwinServer.start(this.#exe, options);
  }

  public async getVersion(): Promise<string> {
    return this.#version;
  }

  public static async fromExe(exe: URL): Promise<Sdk> {
    const out = await execAsync({
      command: exe,
      encoding: "utf-8",
      args: ["version", "--format", "json"],
      timeout: 10,
    });
    const version = JSON.parse(out.stdout);
    return new Sdk(exe, version.eternaltwin);
  }
}

enum ServerState {
  Init,
  Run,
  Stop,
}

export async function* readServerEvents(chunks: AsyncIterable<Uint8Array>): AsyncGenerator<ServerEvent, void, void> {
  const textFragments = readUtf8(chunks);
  const lines = readLines(textFragments);
  for await (const line of lines) {
    let rawEvent: unknown;
    try {
      rawEvent = JSON.parse(line);
    } catch (e) {
      throw new Error(`failed to parse server event line as JSON: ${line}`);
    }
    const event: ServerEvent = readOrThrow($ServerEvent, JSON_VALUE_READER, rawEvent);
    yield event;
  }
}

async function printAll(lines: AsyncIterable<string>) {
  for await(const line of lines) {
    if (Reflect.has(process.env, "ETERNALTWIN_DEBUG")) {
      process.stderr.write(line);
    }
  }
}

export interface EternaltwinServerOptions {
  /**
   * Configuration profile to use.
   *
   * This corresponds to the `--profile` option of the `eternaltwin backend` command.
   *
   * The recommended values are `sdk` or `test`:
   * - `sdk`: for running Eternaltwin server as part of your application server,
   *   during development
   * - `test`: for running tests
   *
   * Default: `sdk`.
   */
  profile?: string,

  /**
   * Server configuration overrides.
   */
  config?: Config,
}

export class EternaltwinServer {
  #process: ChildProcess;
  #state: ServerState;
  #stdout$: Observable<ServerEvent>;
  #uri: URL | null;
  // #stdout: ServerState;
  // #stderr: ServerState;

  constructor(process: ChildProcess) {
    const stdout = process.stdout;
    const stderr = process.stderr;
    if (stdout === null || stderr === null) {
      throw new Error("failed to retrieve child process pipes");
    }

    this.#process = process;
    this.#state = ServerState.Init;
    this.#stdout$ = rxFrom(readServerEvents(stdout));
    this.#uri = null;
    const textFragments = readUtf8(stderr);
    const lines = readLines(textFragments);
    printAll(lines);
  }

  async #waitReady(): Promise<void> {
    const found$: Observable<ListenEvent | ErrorEvent> = this.#stdout$.pipe(filter((ev: ServerEvent) => ev.event === ServerEventType.Listen || ev.event === ServerEventType.Error)) as Observable<ListenEvent | ErrorEvent>;
    const found: ListenEvent | ErrorEvent = await firstValueFrom(found$);
    switch (found.event) {
      case ServerEventType.Listen: {
        const anyAttrs = found.anyAttributes as readonly [string, unknown][];
        for (const [key, value] of anyAttrs) {
          switch (key) {
            case "uri": {
              const uri = new URL(value as string);
              this.#state = ServerState.Run;
              this.#uri = uri;
              break;
            }
            default: {
              break;
            }
          }
        }
        break;
      }
      default: {
        throw new Error("ServerError");
      }
    }
  }

  public getUri(): URL | null {
    if (this.#uri === null) {
      return null;
    } else {
      return new URL(this.#uri.toString());
    }
  }

  static async start(exe: URL, options: Readonly<EternaltwinServerOptions>  = {}): Promise<EternaltwinServer> {
    const profile = options.profile ?? "sdk";
    const exePath = fileURLToPath(exe);
    const child: ChildProcess = spawn(exePath, ["backend", "--profile", profile, "--format", "jsonl"], {stdio: "pipe"});
    const server = new EternaltwinServer(child);
    await server.#waitReady();
    return server;
  }

  public async stop(): Promise<void> {
    if (this.#state === ServerState.Stop) {
      return;
    }
    this.#state = ServerState.Stop;
    this.#process.kill("SIGTERM");
    this.#stdout$ = NEVER;
  }

  public async [Symbol.asyncDispose]() {
    await this.stop();
  }
}
