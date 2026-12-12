// Minimal ambient types for the runtimes the functions and their tests use.
//
// The functions are plain TypeScript that Node can execute with `--experimental-strip-types`
// (it only erases type annotations). TypeScript itself needs to know about the few globals the
// code touches: Deno's `serve` and environment lookup, and the standard web fetch API. Nothing
// here supplies a runtime value for the tests beyond what each test installs itself.

declare namespace Deno {
  function serve(handler: (request: Request) => Response | Promise<Response>): void;
  const env: {
    get(name: string): string | undefined;
    set(name: string, value: string): void;
    delete(name: string): void;
  };
}
