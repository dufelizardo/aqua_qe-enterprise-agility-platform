*** Comments ***
    Locators de Administração › Pessoas e privacidade (#32). Usam data-testid (doc/QA.md, seção 8).

*** Variables ***
${PEOPLE_TAB}                   css=[data-testid="admin-tab-people"]
${PEOPLE_SEARCH}                css=[data-testid="people-search"]
${PEOPLE_SEARCH_SUBMIT}         css=[data-testid="people-search-submit"]
${PEOPLE_FIRST_ROW}             css=[data-testid="people-row"] >> nth=0
${PEOPLE_FIRST_EXPORT}          css=[data-testid="people-row"] >> nth=0 >> css=[data-testid="people-export"]
${PEOPLE_FIRST_ANONYMIZE}       css=[data-testid="people-row"] >> nth=0 >> css=[data-testid="people-anonymize"]
${PEOPLE_ANONYMIZE_NAME}        css=[data-testid="people-anonymize-name"]
${PEOPLE_ANONYMIZE_CONFIRM}     css=[data-testid="people-anonymize-confirm"]
${PEOPLE_ANONYMIZE_FORM}        css=[data-testid="people-anonymize-form"]
# Resposta a incidentes (#110)
${PEOPLE_FIRST_REVOKE}          css=[data-testid="people-row"] >> nth=0 >> css=[data-testid="people-revoke"]
${PEOPLE_REVOKE_FORM}           css=[data-testid="people-revoke-form"]
${PEOPLE_REVOKE_CONFIRM}        css=[data-testid="people-revoke-confirm"]
${AUDIT_EXPORT_FROM}            css=[data-testid="audit-export-from"]
${AUDIT_EXPORT_TO}              css=[data-testid="audit-export-to"]
${AUDIT_EXPORT}                 css=[data-testid="audit-export"]
${SESSIONS_REVOKE_ALL}          css=[data-testid="sessions-revoke-all"]
${SESSIONS_REVOKE_ALL_FORM}     css=[data-testid="sessions-revoke-all-form"]
${SESSIONS_REVOKE_ALL_CONFIRM}  css=[data-testid="sessions-revoke-all-confirm"]
${PEOPLE_NOTICE}                css=[data-testid="people-notice"]
