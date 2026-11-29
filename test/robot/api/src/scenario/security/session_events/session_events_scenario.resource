*** Settings ***
Resource            ../../../flow/security/session_events/session_events_flow.resource

*** Keywords ***
SECURITY - SESSION EVENTS - LOGIN E LOGOUT
    [Documentation]    Cenário do login e do logout pelo navegador registrados na trilha.
    [Arguments]    ${persona}    ${wait}
    Session Events - Login E Logout Na Trilha    ${persona}    ${wait}
