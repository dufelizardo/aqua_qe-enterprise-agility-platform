*** Settings ***
Documentation       Cabeçalhos de segurança HTTP (#108; doc/SECURITY.md, S-02). Chamadas HTTP cruas, sem asserções.
Resource            ../../common/aquaqe_api_common.resource

*** Keywords ***
GET API Path As Persona
    [Arguments]    ${persona}    ${path}
    ${session}=    Get AQuA-QE Session For Persona    ${persona}
    ${response}=    GET On Session    ${session}    ${path}    expected_status=ANY
    Log    ${response.status_code} ${response.headers}
    RETURN    ${response}

GET API Path Without Token
    [Arguments]    ${path}
    ${session}=    Get AQuA-QE Anonymous Session
    ${response}=    GET On Session    ${session}    ${path}    expected_status=ANY
    Log    ${response.status_code} ${response.headers}
    RETURN    ${response}

GET UI Path
    [Arguments]    ${path}
    ${session}=    Get AQuA-QE UI Session
    ${response}=    GET On Session    ${session}    ${path}    expected_status=ANY    allow_redirects=${False}
    Log    ${response.status_code} ${response.headers}
    RETURN    ${response}
