import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { firstValueFrom } from 'rxjs';

const API = '/api/v1/admin/people';

/** Pessoa no diretório da Administração (#32; REV-14; SSD 2.2). Só o administrador vê o e-mail. */
export interface PersonAccount {
  id: string;
  name: string;
  username: string | null;
  email: string | null;
  active: boolean;
  anonymized: boolean;
  lastSeenAt: string;
}

/** Endereço do JSON com os dados da pessoa, para baixar. */
export function personalDataUrl(id: string): string {
  return `${API}/${encodeURIComponent(id)}/personal-data`;
}

/** Resultado da revogação de sessões (#110): no IdP, encerrada, falhou ou não se aplica (modo dev). */
export interface Revocation {
  revokedAt: string;
  idp: 'REVOKED' | 'FAILED' | 'NOT_APPLICABLE';
}

/** Mensagem depois de encerrar sessões: avisa quando o Keycloak não encerrou as dele. */
export function revocationMessage(result: Revocation, all: boolean): string {
  const done = all ? 'Todas as sessões foram encerradas.' : 'Sessões encerradas.';
  return result.idp === 'FAILED' ? `${done} O Keycloak não respondeu: encerre lá pelo console.` : done;
}

/**
 * Endereço do JSON da trilha (#110), com a verificação da cadeia, para baixar: do início do dia "de" ao fim do dia
 * "até" (datas AAAA-MM-DD no fuso do navegador). Nulo quando o período está incompleto ou invertido.
 */
export function auditExportUrl(from: string, to: string): string | null {
  if (!from || !to || to < from) {
    return null;
  }
  const start = new Date(`${from}T00:00:00`);
  const end = new Date(`${to}T00:00:00`);
  end.setDate(end.getDate() + 1);
  const params = new URLSearchParams({ from: start.toISOString(), to: end.toISOString() });
  return `/api/v1/audit-events/export?${params.toString()}`;
}

/** A confirmação da anonimização exige digitar o nome atual, sem diferenciar maiúsculas nem espaços nas pontas. */
export function confirmsName(typed: string, name: string): boolean {
  return typed.trim().toLocaleLowerCase('pt-BR') === name.trim().toLocaleLowerCase('pt-BR') && name.trim() !== '';
}

@Injectable({ providedIn: 'root' })
export class PeopleService {
  private readonly http = inject(HttpClient);

  async search(q: string): Promise<PersonAccount[]> {
    const result = await firstValueFrom(this.http.get<{ items: PersonAccount[] }>(API, { params: { q } }));
    return result.items;
  }

  revokeSessions(id: string): Promise<Revocation> {
    return firstValueFrom(this.http.post<Revocation>(`${API}/${encodeURIComponent(id)}/sessions/revoke`, null));
  }

  revokeAllSessions(): Promise<Revocation> {
    return firstValueFrom(this.http.post<Revocation>('/api/v1/admin/sessions/revoke', null));
  }

  anonymize(id: string): Promise<{ id: string; name: string; active: boolean; anonymized: boolean }> {
    return firstValueFrom(this.http.post<{ id: string; name: string; active: boolean; anonymized: boolean }>(
      `${API}/${encodeURIComponent(id)}/anonymize`, null));
  }
}
