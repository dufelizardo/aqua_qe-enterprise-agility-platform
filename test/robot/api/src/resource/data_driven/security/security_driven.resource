*** Comments ***
    Dados da suíte de cabeçalhos de segurança HTTP (#108).

*** Variables ***
${security_headers_persona}     viewer
@{security_headers_spa_paths}   /    /wiki    /manifest.webmanifest
# session_events (#109): login e logout pelo navegador; a espera cobre a entrega assíncrona da trilha
${session_events_persona}       ux
${session_events_wait}          30s
