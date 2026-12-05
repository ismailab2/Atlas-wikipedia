const { defineConfig, devices } = require('@playwright/test');

const inCI = Boolean(process.env.CI);
const baseURL = inCI ? 'http://127.0.0.1:8080' : 'http://127.0.0.1:18081';

module.exports = defineConfig({
    testDir: './src/test/e2e',
    // Les tests partagent la base et WireMock : on les exécute un par un.
    workers: 1,
    forbidOnly: inCI,
    retries: 0,
    timeout: 30_000,
    globalTimeout: 180_000,
    reporter: [
        ['list'],
        ['html', { open: 'never' }],
        ['junit', { outputFile: 'test-results/e2e.xml' }],
    ],
    use: {
        baseURL,
        trace: 'retain-on-failure',
        screenshot: 'only-on-failure',
    },
    projects: [{ name: 'chromium', use: { ...devices['Desktop Chrome'] } }],
    // En local, Compose lance Java 25. En CI, le JAR vient du job Maven « verify ».
    webServer: inCI ? {
        command: 'java -jar target/e2e/atlas.jar',
        url: baseURL,
        reuseExistingServer: false,
        timeout: 90_000,
        stdout: 'pipe',
        stderr: 'pipe',
    } : undefined,
});
