*** Settings ***
Documentation       Suíte dos eventos de sessão na trilha (#109; doc/SECURITY.md, lacuna S-03 e seção 6).
Resource            ../../../src/scenario/security/session_events/session_events_scenario.resource
Resource            ../../../src/resource/config/driven/data_driven.resource
Metadata            Suite    Session Events
Metadata            Owner    AQuA-QE
Metadata            Version    1.0
Metadata            Created On    2026-11-28
Metadata            Project    Layered Keyword Driven Framework (LKDF)

*** Test Cases ***
CT-001 - S-03: Validate Session Events - login e logout pelo navegador na trilha
    [Documentation]    O login pelo navegador (BFF) e o logout aparecem na trilha com a pessoa como autora e alvo;
    ...    depois do logout, a sessão responde 401.
    [Tags]    GET    POST    SessionEvents    HTTP200    HTTP401    S-03    RF-SC16    security    ASVS-V7
    SECURITY - SESSION EVENTS - LOGIN E LOGOUT    ${session_events_persona}    ${session_events_wait}
