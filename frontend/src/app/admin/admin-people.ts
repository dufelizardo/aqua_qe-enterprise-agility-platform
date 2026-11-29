import { DatePipe } from '@angular/common';
import { Component, computed, inject, signal } from '@angular/core';
import { MatSnackBar, MatSnackBarModule } from '@angular/material/snack-bar';
import { RouterLink } from '@angular/router';

import { messageOf, toApiError } from '../core/api-error';
import {
  PeopleService,
  PersonAccount,
  auditExportUrl,
  confirmsName,
  personalDataUrl,
  revocationMessage,
} from './people.service';

/**
 * Administração › Pessoas e privacidade (#32; REV-14; UX/UI 7.10): achar uma pessoa, baixar os dados dela em JSON e
 * anonimizar a conta de quem saiu da organização. Só o administrador da plataforma na unidade raiz.
 */
@Component({
  selector: 'app-admin-people',
  imports: [DatePipe, MatSnackBarModule, RouterLink],
  template: `
    <header class="page-header">
      <p class="eyebrow">Administração</p>
      <nav class="admin-tabs" aria-label="Seções da administração">
        <a routerLink="/admin/organizacao">Estrutura organizacional</a>
        <a routerLink="/admin/workflows">Workflows</a>
        <a routerLink="/admin/gates">Gates</a>
        <a routerLink="/admin/campos-customizados">Campos customizados</a>
        <a routerLink="/admin/responsavel-padrao">Responsável padrão</a>
        <a routerLink="/admin/templates-de-quadro">Templates de quadro</a>
        <a routerLink="/admin/pessoas" class="on" aria-current="page">Pessoas e privacidade</a>
      </nav>
      <h1 data-testid="page-title">Pessoas e privacidade</h1>
      <p class="lead">
        Os dados de cada pessoa, para atender a um pedido dela, a anonimização de quem saiu da organização e o
        encerramento das sessões. Todas as ações ficam na trilha de auditoria.
      </p>
    </header>

    <section class="card">
      <form class="search" (submit)="search($event)" role="search">
        <label class="field">
          Buscar pessoa
          <input
            [value]="query()"
            (input)="query.set(value($event))"
            placeholder="Nome, usuário ou e-mail"
            data-testid="people-search"
          />
        </label>
        <button type="submit" class="btn primary" [disabled]="busy()" data-testid="people-search-submit">Buscar</button>
      </form>

      @if (error()) {
        <p class="error" role="alert" data-testid="people-error">{{ error() }}</p>
      }
      @if (notice()) {
        <p class="notice" role="status" data-testid="people-notice">{{ notice() }}</p>
      }
      @if (people() === null) {
        <p class="muted">Busque pelo nome, pelo usuário ou pelo e-mail.</p>
      } @else if (people()!.length === 0) {
        <p class="muted" data-testid="people-empty">Ninguém encontrado.</p>
      } @else {
        <table class="people">
          <thead>
            <tr><th>Pessoa</th><th>E-mail</th><th>Última atividade</th><th><span class="sr-only">Ações</span></th></tr>
          </thead>
          <tbody>
            @for (person of people(); track person.id) {
              <tr data-testid="people-row" [attr.data-name]="person.name">
                <td>
                  <strong>{{ person.name }}</strong>
                  @if (person.username) {
                    <span class="muted"> · {{ person.username }}</span>
                  }
                  @if (person.anonymized) {
                    <span class="badge" data-testid="people-anonymized">Anonimizada</span>
                  }
                </td>
                <td>{{ person.email ?? '—' }}</td>
                <td>{{ person.lastSeenAt | date: 'dd/MM/yyyy HH:mm' }}</td>
                <td class="actions">
                  <a class="btn" [href]="dataUrl(person.id)" download data-testid="people-export">Baixar dados</a>
                  @if (!person.anonymized) {
                    <button type="button" class="btn" (click)="askRevoke(person)" data-testid="people-revoke">
                      Encerrar sessões
                    </button>
                    <button type="button" class="btn subtle" (click)="ask(person)" data-testid="people-anonymize">
                      Anonimizar
                    </button>
                  }
                </td>
              </tr>
              @if (revoking()?.id === person.id) {
                <tr class="confirm-row">
                  <td colspan="4">
                    <div class="confirm" data-testid="people-revoke-form">
                      <p>
                        {{ person.name }} sai de todos os navegadores e integrações, aqui e no Keycloak, e precisa entrar
                        de novo. Use quando a conta pode ter sido usada por outra pessoa.
                      </p>
                      <div class="row">
                        <button
                          type="button"
                          class="btn danger"
                          [disabled]="busy()"
                          (click)="revoke(person)"
                          data-testid="people-revoke-confirm"
                        >
                          Encerrar sessões
                        </button>
                        <button type="button" class="btn" (click)="revoking.set(null)">Cancelar</button>
                      </div>
                    </div>
                  </td>
                </tr>
              }
              @if (confirming()?.id === person.id) {
                <tr class="confirm-row">
                  <td colspan="4">
                    <form class="confirm" (submit)="anonymize($event, person)" data-testid="people-anonymize-form">
                      <p>
                        A conta fica inativa e perde os papéis. Nome, usuário e e-mail saem; visitas, favoritos, avisos e
                        preferências são apagados. O conteúdo que a pessoa criou fica, com o nome "Pessoa removida".
                        <strong>Não dá para desfazer.</strong>
                      </p>
                      <label class="field">
                        Para confirmar, digite o nome: {{ person.name }}
                        <input
                          [value]="typed()"
                          (input)="typed.set(value($event))"
                          (keydown.escape)="confirming.set(null)"
                          data-testid="people-anonymize-name"
                        />
                      </label>
                      <div class="row">
                        <button
                          type="submit"
                          class="btn danger"
                          [disabled]="busy() || !matches(person)"
                          data-testid="people-anonymize-confirm"
                        >
                          Anonimizar
                        </button>
                        <button type="button" class="btn" (click)="confirming.set(null)">Cancelar</button>
                      </div>
                    </form>
                  </td>
                </tr>
              }
            }
          </tbody>
        </table>
      }
    </section>

    <section class="card incident" aria-labelledby="incident-title">
      <h2 id="incident-title">Resposta a incidentes</h2>
      <p class="muted">
        Para um incidente de segurança: baixe a trilha de auditoria de um período, com a verificação da cadeia de hash, e
        encerre as sessões de todos. As duas ações ficam na trilha.
      </p>
      <div class="search">
        <label class="field">
          De
          <input type="date" [value]="exportFrom()" (input)="exportFrom.set(value($event))" data-testid="audit-export-from" />
        </label>
        <label class="field">
          Até (inclusive)
          <input type="date" [value]="exportTo()" (input)="exportTo.set(value($event))" data-testid="audit-export-to" />
        </label>
        @if (exportUrl(); as url) {
          <a class="btn" [href]="url" download data-testid="audit-export">Baixar trilha</a>
        }
      </div>
      <div class="row">
        @if (confirmingAll()) {
          <p class="warn" data-testid="sessions-revoke-all-form">
            Todos saem, inclusive você, aqui e no Keycloak, e precisam entrar de novo.
          </p>
          <button
            type="button"
            class="btn danger"
            [disabled]="busy()"
            (click)="revokeAll()"
            data-testid="sessions-revoke-all-confirm"
          >
            Encerrar todas
          </button>
          <button type="button" class="btn" (click)="confirmingAll.set(false)">Cancelar</button>
        } @else {
          <button type="button" class="btn subtle" (click)="confirmingAll.set(true)" data-testid="sessions-revoke-all">
            Encerrar todas as sessões
          </button>
        }
      </div>
    </section>
  `,
  styles: `
    .page-header { margin-bottom: 16px; }
    .incident { margin-top: 16px; }
    .incident h2 { margin: 0 0 4px; font-size: 18px; }
    .warn { margin: 0; align-self: center; color: var(--danger); font-size: 13px; }
    .eyebrow { margin: 0; font-size: 12px; font-weight: 700; text-transform: uppercase; color: var(--text-secondary); }
    h1 { margin: 4px 0; font-size: 30px; font-weight: 800; }
    .lead { margin: 0; color: var(--text-secondary); max-width: 760px; }
    .admin-tabs { display: flex; flex-wrap: wrap; gap: 12px; margin: 6px 0; }
    .admin-tabs a { color: var(--text-secondary); text-decoration: none; font-weight: 600; }
    .admin-tabs a.on { color: var(--text); border-bottom: 2px solid var(--navy-900, currentColor); }
    .card { padding: 16px; border: 1px solid var(--border); border-radius: 12px; background: var(--surface); }
    .search { display: flex; flex-wrap: wrap; gap: 8px; align-items: end; }
    .field { display: grid; gap: 4px; font-size: 13px; font-weight: 600; max-width: 420px; flex: 1 1 260px; }
    input { min-height: 32px; padding: 0 8px; border: 1px solid var(--border-strong); border-radius: 6px; font: inherit; background: var(--surface); color: var(--text); }
    .people { width: 100%; margin-top: 12px; border-collapse: collapse; }
    .people th { text-align: left; font-size: 12px; color: var(--text-secondary); padding: 6px 8px; border-bottom: 1px solid var(--border); }
    .people td { padding: 8px; border-bottom: 1px solid var(--border); vertical-align: top; }
    .actions { white-space: nowrap; text-align: right; }
    .actions .btn + .btn { margin-left: 6px; }
    .badge { margin-left: 6px; padding: 1px 6px; border-radius: 999px; font-size: 11px; background: var(--surface-muted); color: var(--text-secondary); }
    .confirm p { margin: 0 0 8px; max-width: 760px; }
    .row { display: flex; gap: 6px; margin-top: 8px; }
    .btn.danger { background: var(--danger); color: #fff; border-color: var(--danger); }
    .muted { color: var(--text-secondary); font-size: 13px; }
    .error { color: var(--danger); }
    .notice { margin: 8px 0 0; padding: 6px 10px; border-radius: 6px; background: var(--surface-muted); }
    .sr-only { position: absolute; width: 1px; height: 1px; overflow: hidden; clip: rect(0 0 0 0); }
    @media (max-width: 700px) { .people thead { display: none; } .people td { display: block; border: 0; padding: 4px 0; } .people tr { display: block; padding: 8px 0; border-bottom: 1px solid var(--border); } .actions { text-align: left; } }
  `,
})
export class AdminPeople {
  private readonly api = inject(PeopleService);
  private readonly snackBar = inject(MatSnackBar);

  protected readonly query = signal('');
  protected readonly people = signal<PersonAccount[] | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  protected readonly confirming = signal<PersonAccount | null>(null);
  protected readonly typed = signal('');
  protected readonly revoking = signal<PersonAccount | null>(null);
  /** Resultado do encerramento de sessões, fixo na tela até a próxima ação (#110). */
  protected readonly notice = signal<string | null>(null);
  protected readonly confirmingAll = signal(false);
  protected readonly exportFrom = signal('');
  protected readonly exportTo = signal('');
  protected readonly exportUrl = computed(() => auditExportUrl(this.exportFrom(), this.exportTo()));

  protected value(event: Event): string {
    return (event.target as HTMLInputElement).value;
  }

  protected dataUrl(id: string): string {
    return personalDataUrl(id);
  }

  protected matches(person: PersonAccount): boolean {
    return confirmsName(this.typed(), person.name);
  }

  protected async search(event: Event): Promise<void> {
    event.preventDefault();
    this.busy.set(true);
    this.error.set(null);
    this.confirming.set(null);
    this.notice.set(null);
    try {
      this.people.set(await this.api.search(this.query().trim()));
    } catch (err) {
      this.error.set(messageOf(toApiError(err)));
    } finally {
      this.busy.set(false);
    }
  }

  protected ask(person: PersonAccount): void {
    this.typed.set('');
    this.revoking.set(null);
    this.confirming.set(person);
  }

  protected askRevoke(person: PersonAccount): void {
    this.confirming.set(null);
    this.revoking.set(person);
  }

  protected async revoke(person: PersonAccount): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const result = await this.api.revokeSessions(person.id);
      this.revoking.set(null);
      this.notice.set(`${person.name}: ${revocationMessage(result, false)}`);
    } catch (err) {
      this.error.set(messageOf(toApiError(err)));
    } finally {
      this.busy.set(false);
    }
  }

  protected async revokeAll(): Promise<void> {
    this.busy.set(true);
    this.error.set(null);
    try {
      const result = await this.api.revokeAllSessions();
      this.confirmingAll.set(false);
      this.notice.set(revocationMessage(result, true));
    } catch (err) {
      this.error.set(messageOf(toApiError(err)));
    } finally {
      this.busy.set(false);
    }
  }

  protected async anonymize(event: Event, person: PersonAccount): Promise<void> {
    event.preventDefault();
    if (!this.matches(person)) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    try {
      const result = await this.api.anonymize(person.id);
      this.people.update((list) =>
        (list ?? []).map((p) =>
          p.id === person.id ? { ...p, name: result.name, username: null, email: null, active: false, anonymized: true } : p,
        ),
      );
      this.confirming.set(null);
      this.snackBar.open('Conta anonimizada.', 'OK', { duration: 4000 });
    } catch (err) {
      this.error.set(messageOf(toApiError(err)));
    } finally {
      this.busy.set(false);
    }
  }
}
