import { defineConfig } from 'vitest/config';

/** The first test of a file loads its pages, which can take longer than 5 seconds on a slow PC. */
export default defineConfig({
  test: { testTimeout: 30_000 },
});
