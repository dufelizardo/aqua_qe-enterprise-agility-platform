*** Settings ***
Documentation       Administração › Estrutura organizacional pelo navegador (UX/UI 7.10; SSD 3.2 e 2.1).
Resource            ../../src/scenario/admin/admin_scenario.resource
Resource            ../../src/resource/data_driven/admin/admin_driven.resource
Test Setup          PREREQUISITE: OPEN BROWSER ON ADMIN
Test Teardown       TEARDOWN: CLOSE BROWSER
Metadata            Suite    Admin Organization
Metadata            Owner    AQuA-QE
Metadata            Version    1.0
Metadata            Created On    2026-11-20
Metadata            Project    Layered Keyword Driven Framework (LKDF)

*** Test Cases ***
CT-001 - ADR-14: Validate Admin - criar Portfólio sob a raiz
    [Documentation]    O administrador cria um Portfólio; ele aparece na árvore e fica selecionado.
    [Tags]    UI    Admin    ADR-14    smoke
    ADMIN ORG - CRIAR PORTFOLIO    ${admin_username}    ${admin_display_name}    ${admin_root_name}
    ...    ${admin_portfolio_base}    ${admin_portfolio_label}

CT-002 - ADR-14: Validate Admin - renomear unidade
    [Documentation]    O novo nome aparece no detalhe e na árvore.
    [Tags]    UI    Admin    ADR-14
    ADMIN ORG - RENOMEAR UNIDADE    ${admin_username}    ${admin_display_name}    ${admin_root_name}
    ...    ${admin_portfolio_base}    ${admin_portfolio_label}

CT-003 - REV-04: Validate Admin - Cadeia compartilhada entre Portfólios (cenário C2)
    [Documentation]    A Cadeia sob o Portfólio A passa a atender ao Portfólio B.
    [Tags]    UI    Admin    REV-04
    ADMIN ORG - CADEIA COMPARTILHADA    ${admin_username}    ${admin_display_name}    ${admin_root_name}
    ...    ${admin_portfolio_base}    ${admin_portfolio_label}    ${admin_cadeia_base}    ${admin_cadeia_label}

CT-004 - REV-01: Validate Admin - sem PLATFORM_ADMIN não há acesso à Administração
    [Documentation]    O item Admin não aparece e o endereço leva de volta à home.
    [Tags]    UI    Admin    REV-01    security    ASVS-V4
    ADMIN ORG - SEM ACESSO    ${admin_pm_username}    ${admin_pm_display_name}

CT-005 - SSD-3.2: Validate Admin - desativar unidade pede confirmação com o que está ligado
    [Documentation]    #35: o aviso lista a subunidade ativa; Cancelar mantém a unidade ativa; Desativar a desativa.
    [Tags]    UI    Admin    SSD-3.2
    ADMIN ORG - DESATIVAR COM CONFIRMACAO    ${admin_username}    ${admin_display_name}    ${admin_root_name}
    ...    ${admin_portfolio_base}    ${admin_portfolio_label}    ${admin_cadeia_base}    ${admin_cadeia_label}
    ...    ${admin_deactivate_impact}

CT-006 - SSD-3.3: Validate Admin - workflow próprio da unidade, nova versão e voltar a herdar
    [Documentation]    #49: a Cadeia personaliza o fluxo de Feature, acrescenta um status com transição, publica a v2
    ...    e volta a herdar o de cima.
    [Tags]    UI    Admin    SSD-3.3    F05
    ADMIN WORKFLOWS - PERSONALIZAR E PUBLICAR    ${admin_username}    ${admin_display_name}    ${admin_root_name}
    ...    ${admin_portfolio_base}    ${admin_portfolio_label}    ${admin_cadeia_base}    ${admin_cadeia_label}
    ...    ${admin_workflow_name}    ${admin_workflow_status}    ${admin_workflow_key}    ${admin_workflow_from}

CT-007 - REV-14: Validate Admin - pessoas e privacidade, baixar dados e confirmar anonimização
    [Documentation]    #32: o administrador baixa os dados da pessoa em JSON; "Anonimizar" só libera com o nome digitado.
    [Tags]    UI    Admin    Privacy    REV-14
    ADMIN PEOPLE - EXPORTAR E CONFIRMAR ANONIMIZACAO    ${admin_username}    ${admin_display_name}    ${admin_people_search}

CT-008 - S-04: Validate Admin - resposta a incidentes, encerrar sessões e baixar a trilha
    [Documentation]    #110: o administrador encerra as sessões de uma pessoa e baixa a trilha de hoje, com a verificação.
    [Tags]    UI    Admin    IncidentResponse    S-04
    ADMIN PEOPLE - RESPOSTA A INCIDENTES    ${admin_username}    ${admin_display_name}    ${admin_incident_search}
