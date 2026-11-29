*** Settings ***
Documentation       Suíte da resposta a incidentes (#110; doc/SECURITY.md, lacuna S-04): revogar sessões e exportar a
...                 trilha. A revogação de todas as sessões fica só no JUnit: aqui derrubaria os tokens das outras suítes.
Resource            ../../../src/scenario/security/incident_response/incident_response_scenario.resource
Resource            ../../../src/resource/config/driven/data_driven.resource
Metadata            Suite    Incident Response
Metadata            Owner    AQuA-QE
Metadata            Version    1.0
Metadata            Created On    2026-11-29
Metadata            Project    Layered Keyword Driven Framework (LKDF)

*** Test Cases ***
CT-001 - S-04: Validate Incident Response - revogar as sessões de uma pessoa
    [Documentation]    O administrador encerra as sessões de uma pessoa: o navegador e o token de antes respondem 401
    ...    SESSION_REVOKED, o Keycloak encerra as dele e a ação fica na trilha.
    [Tags]    POST    GET    IncidentResponse    HTTP200    HTTP401    S-04    RF-SC18    security    ASVS-V3
    SECURITY - INCIDENT RESPONSE - REVOGAR SESSOES DE UMA PESSOA
    ...    ${incident_revoked_persona}    ${incident_admin}    ${incident_wait}

CT-002 - S-04: Validate Incident Response - só o administrador revoga e exporta
    [Documentation]    Quem não é administrador recebe 403 ao revogar e ao exportar.
    [Tags]    POST    GET    IncidentResponse    HTTP403    S-04    security    ASVS-V4
    SECURITY - INCIDENT RESPONSE - SO O ADMINISTRADOR    ${incident_denied_persona}

CT-003 - S-04: Validate Incident Response - exportar a trilha de um período
    [Documentation]    A exportação traz o trecho contíguo e encadeado, com a verificação válida, e vai para a trilha.
    [Tags]    GET    IncidentResponse    HTTP200    S-04    RF-SC09    security    ASVS-V7
    SECURITY - INCIDENT RESPONSE - EXPORTAR A TRILHA    ${incident_admin}    ${incident_wait}

CT-004 - S-04: Validate Incident Response - exportação sem o período
    [Documentation]    Sem o início do período, a exportação responde 400.
    [Tags]    GET    IncidentResponse    HTTP400    S-04    security
    SECURITY - INCIDENT RESPONSE - EXPORTACAO SEM PERIODO    ${incident_admin}
