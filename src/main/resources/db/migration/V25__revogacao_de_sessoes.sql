-- Revogação de sessões (#110; doc/SECURITY.md, lacuna S-04): marco de revogação por conta ou de todas. A sessão do
-- navegador ou o token Bearer autenticado antes do marco é recusado (401) na próxima requisição.
create table identity.session_revocation (
    -- '*' para todas as sessões, ou o subject (sub do IdP) da conta.
    scope      text        primary key,
    revoked_at timestamptz not null,
    revoked_by uuid        references identity.user_account (id)
);
