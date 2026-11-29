*** Settings ***
Documentation       Cabeçalhos de segurança HTTP (#108; ASVS V14.4): confere os cabeçalhos da API e do SPA.
Library             Collections
Resource            ../../../pom/security/security_headers/security_headers_pom.resource

*** Keywords ***
Response Should Have Common Security Headers
    [Documentation]    Cabeçalhos que toda resposta leva, da API e do SPA.
    [Arguments]    ${response}
    Should Contain    ${response.headers}[Content-Security-Policy]    frame-ancestors 'none'
    Should Be Equal    ${response.headers}[X-Content-Type-Options]    nosniff
    Should Be Equal    ${response.headers}[X-Frame-Options]    DENY
    Should Be Equal    ${response.headers}[Referrer-Policy]    strict-origin-when-cross-origin
    Should Contain    ${response.headers}[Permissions-Policy]    camera=()
    # Sem TLS no ambiente local e no de dev, o HSTS não é enviado (vai com a produção, #25).
    Dictionary Should Not Contain Key    ${response.headers}    Strict-Transport-Security

Security Headers - API
    [Documentation]    Respostas da API, com login, sem login (401) e da saúde: CSP que não libera nada.
    [Arguments]    ${persona}
    ${responses}=    Create List
    ${me}=    GET API Path As Persona    ${persona}    ${API_BASE_PATH}/me
    Should Be Equal As Integers    ${me.status_code}    200
    Append To List    ${responses}    ${me}
    ${anonymous}=    GET API Path Without Token    ${API_BASE_PATH}/me
    Should Be Equal As Integers    ${anonymous.status_code}    401
    Append To List    ${responses}    ${anonymous}
    ${health}=    GET API Path Without Token    /actuator/health
    Should Be Equal As Integers    ${health.status_code}    200
    Append To List    ${responses}    ${health}
    FOR    ${response}    IN    @{responses}
        Response Should Have Common Security Headers    ${response}
        Should Contain    ${response.headers}[Content-Security-Policy]    default-src 'none'
    END

Security Headers - SPA
    [Documentation]    Respostas do nginx do SPA (página inicial, rota interna e manifesto): CSP sem script embutido.
    [Arguments]    @{paths}
    FOR    ${path}    IN    @{paths}
        ${response}=    GET UI Path    ${path}
        Should Be Equal As Integers    ${response.status_code}    200
        Response Should Have Common Security Headers    ${response}
        ${csp}=    Set Variable    ${response.headers}[Content-Security-Policy]
        Should Contain    ${csp}    script-src 'self';
        Should Not Contain    ${csp}    unsafe-eval
        Should Not Match Regexp    ${csp}    script-src[^;]*unsafe-inline
        Should Not Contain    ${response.text}    <script>
    END
