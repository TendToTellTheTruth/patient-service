import { pathToFileURL } from 'node:url';

import { createLocalDentalAgentSystem } from './local-system.js';

export { createDentalAgentServer } from './stream-server.js';

async function main() {
  const system = createLocalDentalAgentSystem();
  await system.start();
  const stop = async () => {
    await system.stop();
    process.exit(0);
  };
  process.once('SIGINT', stop);
  process.once('SIGTERM', stop);
}

if (process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href) {
  main().catch((error) => {
    console.error(error.message);
    process.exit(1);
  });
}
