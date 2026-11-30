import { test, expect } from '@playwright/test';
import AxeBuilder from '@axe-core/playwright';
async function login(page: any, name: string) {
  await page.goto('/');
  await page.getByLabel('Demo identity').selectOption(name);
  await page.getByRole('button', { name: 'Open workspace' }).click();
  await expect(page.getByRole('heading', { name: 'Overview', exact: true })).toBeVisible();
}
async function nav(page: any, name: string) {
  await page
    .getByRole('navigation', { name: 'Main navigation' })
    .getByRole('button', { name, exact: true })
    .click();
}
test('import, matching, split proposal, independent approval and recovery', async ({
  page,
  browser,
}) => {
  await login(page, 'alex');
  await expect(page.getByRole('heading', { name: 'Overview', exact: true })).toBeVisible();
  expect(
    (await new AxeBuilder({ page }).analyze()).violations.map((v) => ({
      id: v.id,
      nodes: v.nodes.map((n) => n.html),
    })),
  ).toEqual([]);
  if (await page.getByRole('button', { name: 'Load fictional walkthrough' }).isVisible())
    await page.getByRole('button', { name: 'Load fictional walkthrough' }).click();
  await nav(page, 'Reconciliation');
  await expect(
    page.getByText('Reference, currency and outstanding amount agree.', { exact: true }),
  ).toBeVisible({ timeout: 20000 });
  const split = page.getByRole('row').filter({ hasText: 'PAY-2002' });
  await split.getByRole('button', { name: 'Investigate' }).click();
  await page.getByLabel('Allocate to INV-1002').fill('600');
  await page.getByLabel('Allocate to INV-1003').fill('400');
  await page
    .getByLabel('Evidence and reason')
    .fill('Settlement remittance covers both Alder Street invoices.');
  await page.getByRole('button', { name: 'Submit for independent review' }).click();
  await expect(page.getByRole('status')).toContainText('Proposal submitted');
  expect(
    (await new AxeBuilder({ page }).analyze()).violations.map((v) => ({
      id: v.id,
      nodes: v.nodes.map((n) => n.html),
    })),
  ).toEqual([]);
  const supervisorContext = await browser.newContext();
  const supervisor = await supervisorContext.newPage();
  await login(supervisor, 'morgan');
  await nav(supervisor, 'Approvals');
  await supervisor
    .getByLabel('Review note')
    .fill('Independently checked both invoice amounts against remittance.');
  const proposal = supervisor.locator('.proposal').filter({ hasText: 'PAY-2002' });
  await proposal.getByRole('button', { name: 'Approve allocation' }).click();
  await expect(proposal.getByText('APPROVED', { exact: true })).toBeVisible();
  await nav(supervisor, 'Reconciliation');
  await expect(supervisor.getByRole('row').filter({ hasText: 'PAY-2002' })).toContainText(
    '$0.00 remaining',
  );
  await nav(page, 'Replay lab');
  await page.getByLabel('Simulate interruption').check();
  const queued = page.waitForResponse(
    (r) => r.url().endsWith('/api/runs') && r.request().method() === 'POST',
  );
  await page.getByRole('button', { name: 'Queue recovery demonstration' }).click();
  const runId = (await (await queued).json()).id;
  const job = page.locator('tr[data-run-id=\"' + runId + '\"]');
  await expect(job).toContainText('COMPLETED', { timeout: 30000 });
  await expect(job.getByRole('cell').nth(3)).toHaveText('2');
  await nav(page, 'Audit trail');
  await expect(page.getByText('INTERRUPTION_SIMULATED', { exact: true })).toBeVisible();
  await expect(page.getByText('APPROVED', { exact: true })).toBeVisible();
  await page.setViewportSize({ width: 390, height: 844 });
  expect(
    (await new AxeBuilder({ page }).analyze()).violations.map((v) => ({
      id: v.id,
      nodes: v.nodes.map((n) => n.html),
    })),
  ).toEqual([]);
  await page.screenshot({ path: '../docs/images/mobile-audit.png', fullPage: true });
  await supervisorContext.close();
});
test('auditor has read access without import or allocation controls', async ({ page }) => {
  await login(page, 'casey');
  await nav(page, 'Imports');
  await expect(page.getByRole('button', { name: 'Validate and import' })).toBeDisabled();
  await nav(page, 'Approvals');
  await expect(page.getByRole('button', { name: 'Submit for independent review' })).toHaveCount(0);
});
