*** Comments ***
    Dados da suíte de cabeçalhos de segurança HTTP (#108).

*** Variables ***
${security_headers_persona}     viewer
@{security_headers_spa_paths}   /    /wiki    /manifest.webmanifest
# session_events (#109): login e logout pelo navegador; a espera cobre a entrega assíncrona da trilha
${session_events_persona}       ux
${session_events_wait}          30s
# incident_response (#110): a persona que tem as sessões revogadas, o administrador e quem não pode
${incident_revoked_persona}     squad
${incident_admin}               admin
${incident_denied_persona}      tl
${incident_wait}                30s
