*** Settings ***
Documentation       Ações em Administração › Pessoas e privacidade (#32). Sem asserções.
Library             Browser
Library             OperatingSystem
Resource            ../../resource/locators/privacy/privacy_locator.resource

*** Keywords ***
Click People Tab
    Click    ${PEOPLE_TAB}

Search People
    [Arguments]    ${text}
    Fill Text    ${PEOPLE_SEARCH}    ${text}
    Click    ${PEOPLE_SEARCH_SUBMIT}
    Wait For Elements State    ${PEOPLE_FIRST_ROW}    visible    timeout=30s

Get First Person Name
    ${name}=    Get Attribute    ${PEOPLE_FIRST_ROW}    data-name
    RETURN    ${name}

Download First Person Data
    [Documentation]    Clica em "Baixar dados" e devolve o nome sugerido e o texto do JSON baixado.
    ${promise}=    Promise To Wait For Download
    Click    ${PEOPLE_FIRST_EXPORT}
    ${file}=    Wait For    ${promise}
    ${text}=    Get File    ${file}[saveAs]    encoding=UTF-8
    RETURN    ${file}[suggestedFilename]    ${text}

Open Anonymize Confirmation
    Click    ${PEOPLE_FIRST_ANONYMIZE}
    Wait For Elements State    ${PEOPLE_ANONYMIZE_FORM}    visible    timeout=30s

Type Anonymize Name
    [Arguments]    ${text}
    Fill Text    ${PEOPLE_ANONYMIZE_NAME}    ${text}

Is Anonymize Confirm Enabled
    ${states}=    Get Element States    ${PEOPLE_ANONYMIZE_CONFIRM}
    ${enabled}=    Evaluate    'enabled' in $states
    RETURN    ${enabled}

Cancel Anonymize With Escape
    Press Keys    ${PEOPLE_ANONYMIZE_NAME}    Escape
    Wait For Elements State    ${PEOPLE_ANONYMIZE_FORM}    detached    timeout=30s

Revoke First Person Sessions
    [Documentation]    "Encerrar sessões" na primeira linha e confirma.
    Click    ${PEOPLE_FIRST_REVOKE}
    Wait For Elements State    ${PEOPLE_REVOKE_FORM}    visible    timeout=30s
    Click    ${PEOPLE_REVOKE_CONFIRM}

Get People Notice
    Wait For Elements State    ${PEOPLE_NOTICE}    visible    timeout=30s
    ${text}=    Get Text    ${PEOPLE_NOTICE}
    RETURN    ${text}

Fill Audit Export Period
    [Arguments]    ${from}    ${to}
    Fill Text    ${AUDIT_EXPORT_FROM}    ${from}
    Fill Text    ${AUDIT_EXPORT_TO}    ${to}

Download Audit Export
    [Documentation]    Clica em "Baixar trilha" e devolve o nome sugerido e o texto do JSON baixado.
    ${promise}=    Promise To Wait For Download
    Click    ${AUDIT_EXPORT}
    ${file}=    Wait For    ${promise}
    ${text}=    Get File    ${file}[saveAs]    encoding=UTF-8
    RETURN    ${file}[suggestedFilename]    ${text}

Open Revoke All Confirmation
    Click    ${SESSIONS_REVOKE_ALL}
    Wait For Elements State    ${SESSIONS_REVOKE_ALL_FORM}    visible    timeout=30s

Is Revoke All Confirm Visible
    ${count}=    Get Element Count    ${SESSIONS_REVOKE_ALL_CONFIRM}
    RETURN    ${{ $count > 0 }}
