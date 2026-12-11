import { spawnSync } from "node:child_process";
import { existsSync } from "node:fs";
import { resolve } from "node:path";
import { Command } from "commander";

const FAVRO_CLI_PATH = resolve(__dirname, "../../vendor/favro/favro.cjs");

/**
 * Executes the bundled Favro CLI and forwards all arguments unchanged.
 */
function runFavroCli(args: string[]): void {
  if (!existsSync(FAVRO_CLI_PATH)) {
    console.error(`ERROR: Fant ikke Favro CLI: ${FAVRO_CLI_PATH}`);
    process.exit(1);
  }

  const result = spawnSync(process.execPath, [FAVRO_CLI_PATH, ...args], {
    stdio: "inherit",
  });

  if (result.error) {
    console.error(`ERROR: Kunne ikke kjøre Favro CLI: ${result.error.message}`);
    process.exit(1);
  }

  if ((result.status ?? 1) !== 0) {
    console.error(
      'TIP: Hvis feilen gjelder autentisering, kjør "bidrag-cli favro login" for å oppdatere Favro-tokenet.',
    );
  }

  process.exit(result.status ?? 1);
}

/**
 * Registers the bundled Favro CLI as a passthrough subcommand.
 */
export default function init(program: Command): void {
  program
    .command("favro")
    .description("Les og oppdater Favro-kort med den medfølgende favroclient")
    .helpOption(false)
    .allowUnknownOption(true)
    .allowExcessArguments(true)
    .action((_options, command: Command) => {
      runFavroCli(command.args);
    });
}
