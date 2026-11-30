import { Injectable } from '@angular/core';
export interface Invoice {
  id: string;
  reference: string;
  customer: string;
  currency: string;
  amount: number;
  remaining: number;
}
export interface Payment {
  id: string;
  reference: string;
  invoiceReference: string;
  currency: string;
  amount: number;
  remaining: number;
}
export interface Allocation {
  invoiceId: string;
  reference: string;
  amount: number;
}
export interface Proposal {
  id: string;
  paymentId: string;
  paymentReference: string;
  proposedBy: string;
  reviewedBy: string;
  status: string;
  reason: string;
  reviewNote: string;
  version: number;
  createdAt: string;
  lines: Allocation[];
}
export interface Result {
  paymentId: string;
  outcome: string;
  explanation: string;
  candidates: string[];
}
export interface Run {
  id: string;
  ruleVersion: string;
  status: string;
  attempts: number;
  pauseOnce: boolean;
  replayOf: string;
  failure: string;
  createdAt: string;
  results: Result[];
}
export interface Workspace {
  invoices: Invoice[];
  payments: Payment[];
  proposals: Proposal[];
  batches: {
    id: string;
    kind: string;
    filename: string;
    rowCount: number;
    importedBy: string;
    createdAt: string;
  }[];
  runs: Run[];
  audit: {
    id: string;
    actor: string;
    action: string;
    subject: string;
    detail: string;
    createdAt: string;
  }[];
}
export interface User {
  username: string;
  roles: string[];
}
@Injectable({ providedIn: 'root' })
export class Api {
  private csrf?: { token: string; headerName: string };
  async token() {
    this.csrf = await this.request('/csrf');
  }
  async request<T>(path: string, method = 'GET', body?: unknown): Promise<T> {
    const headers: Record<string, string> = {};
    let payload: BodyInit | undefined;
    if (body instanceof FormData || body instanceof URLSearchParams) payload = body;
    else if (body !== undefined) {
      headers['Content-Type'] = 'application/json';
      payload = JSON.stringify(body);
    }
    if (method !== 'GET') {
      if (!this.csrf) await this.token();
      headers[this.csrf!.headerName] = this.csrf!.token;
    }
    const response = await fetch('/api' + path, {
      method,
      headers,
      body: payload,
      credentials: 'same-origin',
    });
    if (!response.ok) {
      let detail = 'Request failed (' + response.status + ').';
      try {
        const error = await response.json();
        detail = error.detail || error.message || detail;
      } catch {}
      throw new Error(detail);
    }
    return response.status === 204 || response.headers.get('Content-Length') === '0'
      ? (undefined as T)
      : ((await response.text().then((t) => (t ? JSON.parse(t) : undefined))) as T);
  }
  async login(username: string, password: string) {
    await this.token();
    await this.request('/login', 'POST', new URLSearchParams({ username, password }));
    await this.token();
  }
  async logout() {
    await this.request('/logout', 'POST');
    await this.token();
  }
}
