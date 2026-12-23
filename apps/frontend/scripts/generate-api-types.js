import { execFileSync } from "node:child_process";
import { createRequire } from "node:module";
import path from "node:path";
import process from "node:process";
import { fileURLToPath } from "node:url";

const frontendRoot = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const require = createRequire(import.meta.url);
const openapiTypescriptRoot = path.dirname(require.resolve("openapi-typescript/package.json"));
const openapiTypescriptCli = path.join(openapiTypescriptRoot, "bin", "cli.js");

// The previous backend still serves login and Deep. Light comes from the Spring backend.
const contracts = [
  ["openapi.json", "src/shared/api/schema.d.ts"],
  ["../backend-spring/openapi.json", "src/shared/api/light-schema.d.ts"],
];

for (const [source, output] of contracts) {
  execFileSync(process.execPath, [openapiTypescriptCli, source, "-o", output], {
    cwd: frontendRoot,
    stdio: "inherit",
  });
}
