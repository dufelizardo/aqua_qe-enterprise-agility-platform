*** Settings ***
Documentation       Login e logout pelo navegador (BFF, ADR-16) com uma sessão HTTP que guarda cookies, como o
...                 navegador, e a consulta da trilha por autor (#109). Chamadas HTTP cruas, sem asserções.
Library             Collections
Resource            ../../common/aquaqe_api_common.resource
Resource            ../../audit/audit_events/audit_events_pom.resource

*** Keywords ***
Open Browser Like Session
    [Documentation]    Sessão HTTP com cookies e redirecionamentos, como o navegador.
    ${http}=    Evaluate    requests.Session()    modules=requests
    RETURN    ${http}

GET Login Page Through The App
    [Documentation]    Começa o login pela aplicação e segue os redirecionamentos até a página de login do Keycloak.
    [Arguments]    ${http}
    ${response}=    Call Method    ${http}    get    ${AQUA_UI_URL}/oauth2/authorization/keycloak
    ...    allow_redirects=${True}
    Log    ${response.status_code} ${response.url}
    RETURN    ${response}

POST Keycloak Login Form
    [Documentation]    Envia usuário e senha para o endereço do formulário e segue até voltar à aplicação.
    [Arguments]    ${http}    ${action}    ${username}    ${password}
    # O Keycloak marca os cookies como Secure; o navegador os envia em localhost mesmo por HTTP, o requests não.
    Evaluate    [setattr(cookie, 'secure', False) for cookie in $http.cookies]
    ${form}=    Create Dictionary    username=${username}    password=${password}
    ${response}=    Call Method    ${http}    post    ${action}    data=${form}    allow_redirects=${True}
    Log    ${response.status_code} ${response.url}
    RETURN    ${response}

GET Me With Browser Session
    [Arguments]    ${http}
    ${headers}=    Create Dictionary    Accept=application/json
    ${response}=    Call Method    ${http}    get    ${AQUA_UI_URL}${API_BASE_PATH}/me    headers=${headers}
    ...    allow_redirects=${False}
    Log    ${response.status_code} ${response.text}
    RETURN    ${response}

POST Logout With Browser Session
    [Documentation]    Logout como o SPA: XHR com o token CSRF do cookie, resposta em JSON.
    [Arguments]    ${http}
    ${xsrf}=    Call Method    ${http.cookies}    get    XSRF-TOKEN
    ${headers}=    Create Dictionary    Accept=application/json    X-XSRF-TOKEN=${xsrf}
    ${response}=    Call Method    ${http}    post    ${AQUA_UI_URL}/logout    headers=${headers}
    ...    allow_redirects=${False}
    Log    ${response.status_code} ${response.text}
    RETURN    ${response}

GET Audit Events By Actor
    [Arguments]    ${actor_id}    ${action}
    ${params}=    Create Dictionary    actorId=${actor_id}    action=${action}
    ${response}=    GET Audit Events As Persona    admin    ${params}
    RETURN    ${response}
