import { Component, OnDestroy, signal, computed } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Api, Workspace, User, Payment, Proposal, Run } from './api';
@Component({
  selector: 'app-root',
  imports: [CommonModule, FormsModule],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App implements OnDestroy {
  user = signal<User | null>(null);
  loading = signal(true);
  busy = signal(false);
  error = signal('');
  notice = signal('');
  page = signal('overview');
  data = signal<Workspace>({
    invoices: [],
    payments: [],
    proposals: [],
    batches: [],
    runs: [],
    audit: [],
  });
  username = 'alex';
  password = 'ClearDemo!2026';
  search = '';
  kind = 'invoices';
  file: File | null = null;
  ruleVersion = 'v1';
  pauseOnce = false;
  selectedRunId = '';
  compareRunId = '';
  paymentId = '';
  reason = '';
  reviewNote = '';
  amounts: Record<string, string> = {};
  timer?: ReturnType<typeof setInterval>;
  destroyed = false;
  nav = [
    { id: 'overview', icon: '◫', title: 'Overview' },
    { id: 'reconcile', icon: '⇄', title: 'Reconciliation' },
    { id: 'approvals', icon: '✓', title: 'Approvals' },
    { id: 'imports', icon: '↥', title: 'Imports' },
    { id: 'audit', icon: '≡', title: 'Audit trail' },
    { id: 'lab', icon: '◇', title: 'Replay lab' },
  ];
  canWrite = computed(
    () => !!this.user()?.roles.some((r) => r === 'ANALYST' || r === 'SUPERVISOR'),
  );
  canReview = computed(() => !!this.user()?.roles.includes('SUPERVISOR'));
  pending = computed(() => this.data().proposals.filter((p) => p.status === 'PENDING'));
  completed = computed(() => this.data().runs.filter((r) => r.status === 'COMPLETED'));
  constructor(public api: Api) {
    void this.init();
  }
  async init() {
    try {
      this.user.set(await this.api.request<User>('/me'));
      await this.refresh();
    } catch {
    } finally {
      this.loading.set(false);
    }
    this.timer = setInterval(() => {
      if (this.user() && !this.busy()) void this.refresh().catch(() => {});
    }, 3000);
  }
  ngOnDestroy() {
    this.destroyed = true;
    clearInterval(this.timer);
  }
  async refresh() {
    const data = await this.api.request<Workspace>('/workspace');
    if (!this.destroyed) this.data.set(data);
  }
  async act(action: () => Promise<unknown>, message = '') {
    if (this.busy()) return;
    this.error.set('');
    this.notice.set('');
    this.busy.set(true);
    try {
      await action();
      if (this.user()) await this.refresh();
      if (message) this.notice.set(message);
    } catch (e) {
      this.error.set(e instanceof Error ? e.message : 'Unable to complete request.');
    } finally {
      this.busy.set(false);
    }
  }
  async signIn() {
    await this.act(async () => {
      await this.api.login(this.username, this.password);
      this.user.set(await this.api.request<User>('/me'));
    }, 'Signed in.');
  }
  async signOut() {
    await this.act(async () => {
      await this.api.logout();
      this.user.set(null);
      this.data.set({
        invoices: [],
        payments: [],
        proposals: [],
        batches: [],
        runs: [],
        audit: [],
      });
    }, '');
  }
  go(id: string) {
    this.page.set(id);
    this.error.set('');
    this.notice.set('');
  }
  title() {
    return this.nav.find((n) => n.id === this.page())?.title || 'Overview';
  }
  date(s: string) {
    return new Intl.DateTimeFormat('en-CA', {
      dateStyle: 'medium',
      timeStyle: 'short',
      timeZone: 'America/Halifax',
    }).format(new Date(s));
  }
  money(n: number, currency: string) {
    return new Intl.NumberFormat('en-CA', { style: 'currency', currency }).format(n);
  }
  payment(id: string) {
    return this.data().payments.find((p) => p.id === id);
  }
  invoice(id: string) {
    return this.data().invoices.find((i) => i.id === id);
  }
  activeRun(): Run | undefined {
    return this.data().runs.find((r) => r.id === this.selectedRunId) || this.data().runs[0];
  }
  result(id: string) {
    return this.activeRun()?.results.find((r) => r.paymentId === id);
  }
  filteredPayments() {
    const q = this.search.toLowerCase();
    return this.data().payments.filter((p) =>
      (p.reference + ' ' + p.invoiceReference + ' ' + (this.result(p.id)?.outcome || ''))
        .toLowerCase()
        .includes(q),
    );
  }
  outcomeCount(outcome: string) {
    return this.activeRun()?.results.filter((r) => r.outcome === outcome).length || 0;
  }
  balances() {
    return ['CAD', 'USD', 'EUR'].map((currency) => ({
      currency,
      total: this.data()
        .payments.filter((p) => p.currency === currency)
        .reduce((s, p) => s + p.remaining, 0),
    }));
  }
  selectedPayment() {
    return this.payment(this.paymentId);
  }
  eligibleInvoices() {
    const p = this.selectedPayment();
    return this.data().invoices.filter((i) => i.currency === p?.currency && i.remaining > 0);
  }
  investigate(p: Payment) {
    this.paymentId = p.id;
    this.amounts = {};
    this.reason = '';
    this.go('approvals');
  }
  selectedFile(event: Event) {
    this.file = (event.target as HTMLInputElement).files?.[0] || null;
  }
  async importFile() {
    await this.act(async () => {
      if (!this.file) throw new Error('Choose a CSV file.');
      const body = new FormData();
      body.append('file', this.file);
      const r = await this.api.request<{ duplicate: boolean; rows: number }>(
        '/imports/' + this.kind,
        'POST',
        body,
      );
      this.notice.set(
        r.duplicate
          ? 'Already imported. No duplicate records were created.'
          : r.rows + ' rows imported successfully.',
      );
    });
  }
  async loadSamples() {
    await this.act(async () => {
      for (const kind of ['invoices', 'payments']) {
        const response = await fetch('/' + kind + '.csv');
        const body = new FormData();
        body.append('file', new File([await response.blob()], kind + '.csv', { type: 'text/csv' }));
        await this.api.request('/imports/' + kind, 'POST', body);
      }
      await this.api.request('/runs', 'POST', { ruleVersion: 'v1', pauseOnce: false });
    }, 'Walkthrough loaded. The first reconciliation run is queued.');
  }
  async reload() {
    await this.act(() => this.refresh());
  }
  async runReplay(id: string) {
    await this.run(id);
  }
  async run(replayOf?: string) {
    await this.act(async () => {
      const result = await this.api.request<{ id: string }>('/runs', 'POST', {
        ruleVersion: this.ruleVersion,
        pauseOnce: this.pauseOnce,
        replayOf: replayOf || null,
      });
      this.selectedRunId = result.id;
    }, 'Run queued. Results appear when processing completes.');
  }
  async propose() {
    await this.act(async () => {
      const lines = Object.entries(this.amounts)
        .filter(([, amount]) => amount && Number(amount) > 0)
        .map(([invoiceId, amount]) => ({ invoiceId, amount }));
      await this.api.request('/proposals', 'POST', {
        paymentId: this.paymentId,
        reason: this.reason,
        lines,
      });
      this.amounts = {};
      this.reason = '';
    }, 'Proposal submitted for independent review. No balances moved yet.');
  }
  async review(p: Proposal, approve: boolean) {
    await this.act(
      async () => {
        await this.api.request('/proposals/' + p.id + (approve ? '/approve' : '/reject'), 'POST', {
          version: p.version,
          note: this.reviewNote,
        });
        this.reviewNote = '';
      },
      approve
        ? 'Allocation approved. Balances and audit history committed together.'
        : 'Proposal rejected. Balances unchanged.',
    );
  }
  differences() {
    const a = this.activeRun(),
      b = this.data().runs.find((r) => r.id === this.compareRunId);
    if (!a || !b) return [];
    return a.results.filter(
      (r) =>
        JSON.stringify([r.outcome, [...r.candidates].sort()]) !==
        JSON.stringify([
          b.results.find((x) => x.paymentId === r.paymentId)?.outcome,
          [...(b.results.find((x) => x.paymentId === r.paymentId)?.candidates || [])].sort(),
        ]),
    );
  }
}
