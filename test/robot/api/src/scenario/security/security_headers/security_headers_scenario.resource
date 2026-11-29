*** Settings ***
Resource            ../../../flow/security/security_headers/security_headers_flow.resource

*** Keywords ***
SECURITY - HEADERS - API
    [Documentation]    Cenário dos cabeçalhos de segurança das respostas da API.
    [Arguments]    ${persona}
    Security Headers - API    ${persona}

SECURITY - HEADERS - SPA
    [Documentation]    Cenário dos cabeçalhos de segurança das respostas do SPA.
    [Arguments]    @{paths}
    Security Headers - SPA    @{paths}
