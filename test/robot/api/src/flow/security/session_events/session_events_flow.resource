*** Settings ***
Documentation       Eventos de sessão na trilha (#109; doc/SECURITY.md, seção 6): login e logout pelo navegador.
Library             String
Resource            ../../../pom/security/session_events/session_events_pom.resource

*** Keywords ***
Keycloak Login Form Action
    [Documentation]    Endereço do formulário de login do Keycloak, tirado da página.
    [Arguments]    ${page}
    Should Be Equal As Integers    ${page.status_code}    200
    ${matches}=    Get Regexp Matches    ${page.text}    id="kc-form-login"[^>]*action="([^"]+)"    1
    Should Not Be Empty    ${matches}    Formulário de login do Keycloak não encontrado.
    ${action}=    Evaluate    html.unescape($matches[0])    modules=html
    RETURN    ${action}

Session Event Should Be In Trail
    [Documentation]    A ação da pessoa já está na trilha (a entrega é assíncrona).
    [Arguments]    ${actor_id}    ${action}
    ${response}=    GET Audit Events By Actor    ${actor_id}    ${action}
    Should Be Equal As Integers    ${response.status_code}    200
    Should Be True    ${response.json()}[totalItems] >= 1
    ${record}=    Set Variable    ${response.json()}[items][0]
    Should Be Equal    ${record}[action]    ${action}
    Should Be Equal    ${record}[actor][id]    ${actor_id}
    Should Be Equal    ${record}[target][type]    PERSON
    RETURN    ${record}

Session Events - Login E Logout Na Trilha
    [Documentation]    Entra pelo navegador, sai, e a trilha registra session.login e session.logout da pessoa; depois
    ...    do logout, a sessão não vale mais.
    [Arguments]    ${persona}    ${wait}
    ${http}=    Open Browser Like Session
    ${page}=    GET Login Page Through The App    ${http}
    ${action}=    Keycloak Login Form Action    ${page}
    ${back}=    POST Keycloak Login Form    ${http}    ${action}    robot.${persona}    ${AQUA_TEST_PASSWORD}
    Should Be Equal As Integers    ${back.status_code}    200
    Should Start With    ${back.url}    ${AQUA_UI_URL}/home
    ${me}=    GET Me With Browser Session    ${http}
    Should Be Equal As Integers    ${me.status_code}    200
    Should Be Equal    ${me.json()}[username]    robot.${persona}
    ${actor}=    Set Variable    ${me.json()}[id]
    ${logout}=    POST Logout With Browser Session    ${http}
    Should Be Equal As Integers    ${logout.status_code}    200
    Should Contain    ${logout.json()}[redirectUrl]    /protocol/openid-connect/logout
    ${after}=    GET Me With Browser Session    ${http}
    Should Be Equal As Integers    ${after.status_code}    401
    ${login}=    Wait Until Keyword Succeeds    ${wait}    1s    Session Event Should Be In Trail    ${actor}    session.login
    Should Be Equal    ${login}[after][method]    OIDC
    Wait Until Keyword Succeeds    ${wait}    1s    Session Event Should Be In Trail    ${actor}    session.logout
