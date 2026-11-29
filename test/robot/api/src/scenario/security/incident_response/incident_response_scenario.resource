*** Settings ***
Resource            ../../../flow/security/incident_response/incident_response_flow.resource

*** Keywords ***
SECURITY - INCIDENT RESPONSE - REVOGAR SESSOES DE UMA PESSOA
    [Documentation]    Cenário da revogação das sessões de uma pessoa, na aplicação e no Keycloak.
    [Arguments]    ${persona}    ${admin}    ${wait}
    Incident Response - Revogar As Sessoes De Uma Pessoa    ${persona}    ${admin}    ${wait}

SECURITY - INCIDENT RESPONSE - SO O ADMINISTRADOR
    [Documentation]    Cenário da recusa a quem não é administrador.
    [Arguments]    ${persona}
    Incident Response - So O Administrador Revoga E Exporta    ${persona}

SECURITY - INCIDENT RESPONSE - EXPORTAR A TRILHA
    [Documentation]    Cenário da exportação da trilha de um período com a verificação da cadeia.
    [Arguments]    ${admin}    ${wait}
    Incident Response - Exportar A Trilha De Um Periodo    ${admin}    ${wait}

SECURITY - INCIDENT RESPONSE - EXPORTACAO SEM PERIODO
    [Documentation]    Cenário da exportação sem o período completo.
    [Arguments]    ${admin}
    Incident Response - Exportacao Pede O Periodo    ${admin}
