import { Command } from "commander";
import { spawnSync } from "node:child_process";
import { existsSync } from "node:fs";
import { resolve } from "node:path";

interface IDbCopyTarget {
  name: string;
  script: string;
  description: string;
}

const DB_COPY_TARGETS: IDbCopyTarget[] = [
  {
    name: "behandling",
    script: "copy-behandling-prod-to-q1.sh",
    description:
      "Kopier behandlingsdata fra prod/q til q1/q2/lokal (bidrag-behandling)",
  },
  {
    name: "vedtak",
    script: "copy-vedtak-prod-to-q1.sh",
    description:
      "Kopier vedtaksdata fra prod/q til q1/q2/lokal (bidrag-vedtak)",
  },
  {
    name: "belopshistorikk",
    script: "copy-belopshistorikk-prod-to-q1.sh",
    description:
      "Kopier beløpshistorikk fra prod/q til q1/q2/lokal (bidrag-belopshistorikk)",
  },
  {
    name: "grunnlag",
    script: "copy-grunnlag-prod-to-q1.sh",
    description:
      "Kopier grunnlagspakke-data fra prod/q til q1/q2/lokal (bidrag-grunnlag)",
  },
];

/**
 * Resolves the absolute path to a DB copy script in the monorepo's scripts/ directory.
 */
function resolveScriptPath(scriptName: string): string {
  const repoRoot = resolve(__dirname, "../../../..");
  return resolve(repoRoot, "scripts", scriptName);
}

/**
 * Executes the given DB copy bash script with inherited stdio and forwarded arguments.
 */
function runDbCopyScript(target: IDbCopyTarget, args: string[]): void {
  const scriptPath = resolveScriptPath(target.script);
  if (!existsSync(scriptPath)) {
    console.error(`ERROR: Fant ikke script: ${scriptPath}`);
    process.exit(1);
  }

  const result = spawnSync(scriptPath, args, {
    stdio: "inherit",
    env: {
      ...process.env,
      BIDRAG_CLI_COMMAND: `bidrag-cli db-copy ${target.name}`,
    },
  });

  if (result.error) {
    console.error(`ERROR: Kunne ikke kjøre ${scriptPath}: ${result.error.message}`);
    process.exit(1);
  }

  process.exit(result.status ?? 1);
}

/**
 * Registers the `db-copy` command and its app subcommands on the CLI program.
 */
export default function init(program: Command): void {
  const dbCopyCommand = program
    .command("db-copy")
    .description(
      "Kopier maskerte databasedata mellom miljøer (prod -> q1/q2/localhost)",
    );

  for (const target of DB_COPY_TARGETS) {
    dbCopyCommand
      .command(target.name)
      .description(target.description)
      .helpOption(false)
      .allowUnknownOption(true)
      .allowExcessArguments(true)
      .action((_options, command: Command) => {
        runDbCopyScript(target, command.args);
      });
  }
}
