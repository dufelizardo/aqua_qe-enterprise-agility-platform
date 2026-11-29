import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { PeopleService, auditExportUrl, confirmsName, personalDataUrl, revocationMessage } from './people.service';

describe('Pessoas e privacidade (#32)', () => {
  it('a anonimização só confirma com o nome digitado, sem diferenciar maiúsculas', () => {
    expect(confirmsName('  ana souza ', 'Ana Souza')).toBe(true);
    expect(confirmsName('Ana', 'Ana Souza')).toBe(false);
    expect(confirmsName('', '')).toBe(false);
  });

  it('o endereço dos dados da pessoa e a busca', async () => {
    expect(personalDataUrl('a b')).toBe('/api/v1/admin/people/a%20b/personal-data');
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(PeopleService);
    const http = TestBed.inject(HttpTestingController);

    const found = service.search('ana');
    const request = http.expectOne((r) => r.url === '/api/v1/admin/people' && r.params.get('q') === 'ana');
    request.flush({ items: [{ id: '1', name: 'Ana', username: 'ana', email: 'ana@x', active: true, anonymized: false, lastSeenAt: '2026-11-28T10:00:00Z' }] });
    expect((await found)[0].email).toBe('ana@x');

    const done = service.anonymize('1');
    const post = http.expectOne('/api/v1/admin/people/1/anonymize');
    expect(post.request.method).toBe('POST');
    post.flush({ id: '1', name: 'Pessoa removida (0000)', active: false, anonymized: true });
    expect((await done).anonymized).toBe(true);
    http.verify();
  });
  it('encerrar sessões de uma pessoa e de todas (#110)', async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    const service = TestBed.inject(PeopleService);
    const http = TestBed.inject(HttpTestingController);

    const one = service.revokeSessions('a b');
    const post = http.expectOne('/api/v1/admin/people/a%20b/sessions/revoke');
    expect(post.request.method).toBe('POST');
    post.flush({ personId: 'a b', revokedAt: '2026-11-29T10:00:00Z', idp: 'REVOKED' });
    expect(revocationMessage(await one, false)).toBe('Sessões encerradas.');

    const all = service.revokeAllSessions();
    http.expectOne('/api/v1/admin/sessions/revoke').flush({ scope: 'ALL', revokedAt: '2026-11-29T10:00:00Z', idp: 'FAILED' });
    expect(revocationMessage(await all, true)).toContain('O Keycloak não respondeu');
    http.verify();
  });

  it('o endereço da exportação da trilha vai do início do primeiro dia ao fim do último (#110)', () => {
    expect(auditExportUrl('', '2026-11-29')).toBeNull();
    expect(auditExportUrl('2026-11-29', '2026-11-28')).toBeNull();
    const url = new URL(auditExportUrl('2026-11-28', '2026-11-29')!, 'http://x');
    expect(url.pathname).toBe('/api/v1/audit-events/export');
    const from = new Date(url.searchParams.get('from')!);
    const to = new Date(url.searchParams.get('to')!);
    expect(from.getDate()).toBe(28);
    expect(from.getHours()).toBe(0);
    expect(to.getDate()).toBe(30);
    expect(to.getHours()).toBe(0);
  });
});
