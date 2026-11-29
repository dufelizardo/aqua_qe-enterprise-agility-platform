*** Settings ***
Documentation       Resposta a incidentes (#110): revogar sessões e exportar a trilha. Chamadas HTTP cruas, sem asserções.
Resource            ../../common/aquaqe_api_common.resource

*** Keywords ***
POST Revoke Person Sessions As Persona
    [Arguments]    ${persona}    ${person_id}
    ${session}=    Get AQuA-QE Session For Persona    ${persona}
    ${response}=    POST On Session    ${session}    ${API_BASE_PATH}/admin/people/${person_id}/sessions/revoke
    ...    expected_status=ANY
    Log    ${response.status_code} ${response.text}
    RETURN    ${response}

GET Me With Token
    [Documentation]    /me com um token já obtido (ex.: de antes da revogação).
    [Arguments]    ${token}
    ${session}=    Get AQuA-QE Session With Token    ${token}
    ${response}=    GET On Session    ${session}    ${API_BASE_PATH}/me    expected_status=ANY
    Log    ${response.status_code} ${response.text}
    RETURN    ${response}

GET Audit Export As Persona
    [Arguments]    ${persona}    ${params}
    ${session}=    Get AQuA-QE Session For Persona    ${persona}
    ${response}=    GET On Session    ${session}    ${API_BASE_PATH}/audit-events/export    params=${params}
    ...    expected_status=ANY
    Log    ${response.status_code} ${response.headers}
    RETURN    ${response}
