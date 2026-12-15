// Takes screenshots of the running app (http://localhost:8080) for the README / portfolio.
//   cd scripts && npm i playwright && npx playwright install chromium && node screenshots.mjs
import { chromium } from "playwright";
import { mkdirSync } from "node:fs";

const BASE = process.env.BASE_URL || "http://localhost:8080";
const OUT = "../docs/screenshots";
mkdirSync(OUT, { recursive: true });

const browser = await chromium.launch();
const page = await (await browser.newContext({ viewport: { width: 1440, height: 900 } })).newPage();
const shot = async (name) => { await page.waitForTimeout(1500); await page.screenshot({ path: `${OUT}/${name}.jpg`, type: "jpeg", quality: 88 }); console.log("saved", name); };

await page.goto(`${BASE}/#/login`);
await shot("login");

await page.fill("#email", "admin@payguard.demo");
await page.fill("#password", "Demo@1234");
await page.click("button[type=submit]");
await page.waitForSelector(".topbar");

for (const [name, route] of [["dashboard", "dashboard"], ["payments", "payments"], ["fraud-review", "fraud"], ["reconciliation", "reconciliation"], ["notifications", "notifications"], ["settings", "settings"], ["audit", "audit"]]) {
  await page.goto(`${BASE}/#/${route}`);
  await shot(name);
}

// payment drawer
await page.goto(`${BASE}/#/payments`);
await page.waitForSelector("table tbody tr");
await page.click("table tbody tr");
await shot("payment-detail");

// fraud assessment detail
await page.goto(`${BASE}/#/fraud`);
await page.waitForSelector("a.case-link");
const href = await page.getAttribute("a.case-link", "href");
await page.goto(BASE + "/" + href);
await shot("fraud-detail");

await browser.close();
