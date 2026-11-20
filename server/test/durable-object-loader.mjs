// The SQL-backed tests run the Durable Objects' production methods in Node; only the Worker base is replaced.
export async function resolve(specifier, context, nextResolve) {
  if (specifier === "cloudflare:workers") {
    const source = "export class DurableObject { constructor(ctx, env) { this.ctx = ctx; this.env = env; } }";
    return { url: `data:text/javascript,${encodeURIComponent(source)}`, shortCircuit: true };
  }
  // The Worker's own modules import one another without an extension, as its bundler allows.
  if (context.parentURL?.includes("/src/") && /^\.\/[a-z-]+$/.test(specifier)) {
    return nextResolve(`${specifier}.ts`, context);
  }
  return nextResolve(specifier, context);
}
