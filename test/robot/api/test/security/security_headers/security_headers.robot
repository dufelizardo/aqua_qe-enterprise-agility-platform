*** Settings ***
Documentation       Suíte dos cabeçalhos de segurança HTTP (#108; doc/SECURITY.md, lacuna S-02; ASVS V14.4).
Resource            ../../../src/scenario/security/security_headers/security_headers_scenario.resource
Resource            ../../../src/resource/config/driven/data_driven.resource
Metadata            Suite    Security Headers
Metadata            Owner    AQuA-QE
Metadata            Version    1.0
Metadata            Created On    2026-11-28
Metadata            Project    Layered Keyword Driven Framework (LKDF)

*** Test Cases ***
CT-001 - S-02: Validate Security Headers - API (com login, sem login e saúde)
    [Documentation]    Toda resposta da API leva CSP restritiva, frame-ancestors, nosniff, Referrer-Policy e
    ...    Permissions-Policy; sem TLS, não leva HSTS.
    [Tags]    GET    SecurityHeaders    HTTP200    HTTP401    S-02    security    ASVS-V14
    SECURITY - HEADERS - API    ${security_headers_persona}

CT-002 - S-02: Validate Security Headers - SPA (sem script embutido)
    [Documentation]    As páginas do SPA levam os mesmos cabeçalhos, e a CSP não libera script embutido nem eval.
    [Tags]    GET    SecurityHeaders    HTTP200    S-02    security    ASVS-V14
    SECURITY - HEADERS - SPA    @{security_headers_spa_paths}
