*** Settings ***
Documentation       Resposta a incidentes (#110; doc/SECURITY.md, lacuna S-04): revogar as sessões de uma pessoa (na
...                 aplicação e no Keycloak) e exportar a trilha de um período com a verificação da cadeia.
Library             DateTime
Resource            ../../../pom/security/incident_response/incident_response_pom.resource
Resource            ../../../pom/common/aquaqe_api_common.resource
Resource            ../session_events/session_events_flow.resource

*** Keywords ***
Incident Response - Revogar As Sessoes De Uma Pessoa
    [Documentation]    A pessoa entra pelo navegador e tem um token Bearer; o administrador encerra as sessões dela.
    ...    A sessão do navegador e o token de antes respondem 401 SESSION_REVOKED; um token novo vale. A ação fica na
    ...    trilha com o administrador como autor e a pessoa como alvo.
    [Arguments]    ${persona}    ${admin}    ${wait}
    ${http}=    Open Browser Like Session
    ${page}=    GET Login Page Through The App    ${http}
    ${action}=    Keycloak Login Form Action    ${page}
    ${back}=    POST Keycloak Login Form    ${http}    ${action}    robot.${persona}    ${AQUA_TEST_PASSWORD}
    Should Be Equal As Integers    ${back.status_code}    200
    ${me}=    GET Me With Browser Session    ${http}
    Should Be Equal As Integers    ${me.status_code}    200
    ${person}=    Set Variable    ${me.json()}[id]
    ${old_token}=    Get Access Token For Persona    ${persona}
    # O iat dos tokens tem precisão de segundos: a revogação tem de vir num segundo seguinte.
    Sleep    1.1s
    ${revoked}=    POST Revoke Person Sessions As Persona    ${admin}    ${person}
    Should Be Equal As Integers    ${revoked.status_code}    200
    Should Be Equal    ${revoked.json()}[personId]    ${person}
    Should Be Equal    ${revoked.json()}[idp]    REVOKED
    ${browser}=    GET Me With Browser Session    ${http}
    Should Be Equal As Integers    ${browser.status_code}    401
    Should Be Equal    ${browser.json()}[code]    SESSION_REVOKED
    ${bearer}=    GET Me With Token    ${old_token}
    Should Be Equal As Integers    ${bearer.status_code}    401
    ${new_token}=    Get Access Token For Persona    ${persona}
    ${fresh}=    GET Me With Token    ${new_token}
    Should Be Equal As Integers    ${fresh.status_code}    200
    ${admin_id}=    Persona Id    ${admin}
    ${record}=    Wait Until Keyword Succeeds    ${wait}    1s    Revocation Should Be In Trail    ${admin_id}
    Should Be Equal    ${record}[target][id]    ${person}
    Should Be Equal    ${record}[after][idp]    REVOKED

Incident Response - So O Administrador Revoga E Exporta
    [Documentation]    Quem não é administrador recebe 403 nas duas ações.
    [Arguments]    ${persona}
    ${self}=    Persona Id    ${persona}
    ${revoked}=    POST Revoke Person Sessions As Persona    ${persona}    ${self}
    Should Be Equal As Integers    ${revoked.status_code}    403
    ${params}=    Create Dictionary    from=2026-01-01T00:00:00Z    to=2030-01-01T00:00:00Z
    ${exported}=    GET Audit Export As Persona    ${persona}    ${params}
    Should Be Equal As Integers    ${exported.status_code}    403

Incident Response - Exportar A Trilha De Um Periodo
    [Documentation]    A exportação da última hora vem como arquivo JSON, com o trecho contíguo e encadeado, a
    ...    verificação válida e a própria exportação registrada na trilha.
    [Arguments]    ${admin}    ${wait}
    ${from}=    Get Current Date    UTC    - 1 hour    result_format=%Y-%m-%dT%H:%M:%SZ
    ${to}=    Get Current Date    UTC    + 1 minute    result_format=%Y-%m-%dT%H:%M:%SZ
    ${params}=    Create Dictionary    from=${from}    to=${to}
    ${response}=    GET Audit Export As Persona    ${admin}    ${params}
    Should Be Equal As Integers    ${response.status_code}    200
    Should Start With    ${response.headers}[Content-Disposition]    attachment;
    ${body}=    Set Variable    ${response.json()}
    Should Be True    ${body}[verification][segment][valid]
    Should Be True    ${body}[verification][trail][valid]
    ${items}=    Set Variable    ${body}[items]
    Length Should Be    ${items}    ${body}[count]
    Should Be True    ${body}[count] >= 1
    FOR    ${index}    IN RANGE    1    ${body}[count]
        Should Be Equal    ${items}[${index}][prevHash]    ${items}[${index - 1}][hash]
        Should Be Equal As Integers    ${items}[${index}][sequence]    ${{ $items[$index - 1]['sequence'] + 1 }}
    END
    ${admin_id}=    Persona Id    ${admin}
    Wait Until Keyword Succeeds    ${wait}    1s    Export Should Be In Trail    ${admin_id}

Incident Response - Exportacao Pede O Periodo
    [Documentation]    Sem o início do período, a exportação responde 400.
    [Arguments]    ${admin}
    ${params}=    Create Dictionary    to=2030-01-01T00:00:00Z
    ${response}=    GET Audit Export As Persona    ${admin}    ${params}
    Should Be Equal As Integers    ${response.status_code}    400

Persona Id
    [Documentation]    Id da conta da persona, pelo /me.
    [Arguments]    ${persona}
    ${token}=    Get Access Token For Persona    ${persona}
    ${me}=    GET Me With Token    ${token}
    Should Be Equal As Integers    ${me.status_code}    200
    RETURN    ${me.json()}[id]

Revocation Should Be In Trail
    [Arguments]    ${admin_id}
    ${response}=    GET Audit Events By Actor    ${admin_id}    session.revoked
    Should Be Equal As Integers    ${response.status_code}    200
    Should Be True    ${response.json()}[totalItems] >= 1
    RETURN    ${response.json()}[items][0]

Export Should Be In Trail
    [Arguments]    ${admin_id}
    ${response}=    GET Audit Events By Actor    ${admin_id}    audit.exported
    Should Be Equal As Integers    ${response.status_code}    200
    Should Be True    ${response.json()}[totalItems] >= 1
    Should Be Equal    ${response.json()}[items][0][target][type]    AUDIT_TRAIL
