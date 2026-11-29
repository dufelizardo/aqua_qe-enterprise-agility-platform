*** Comments ***
    Dados da suíte de Administração. Usuários robot.<persona> do realm aquaqe-dev; robot.admin tem PLATFORM_ADMIN na
    raiz (aquaqe.access.persona-roles no compose). Os nomes de unidade recebem sufixo aleatório no FLOW.

*** Variables ***
${admin_username}           robot.admin
${admin_display_name}       Alice Admin
${admin_pm_username}        robot.pm
${admin_pm_display_name}    Paula Produto
${admin_root_name}          Empresa
${admin_portfolio_base}     Robot UI Portfólio
${admin_portfolio_label}    Portfólio
${admin_cadeia_base}        Robot UI Cadeia
${admin_cadeia_label}       Cadeia
${admin_deactivate_impact}  1 subunidade ativa abaixo
${admin_workflow_name}      Fluxo padrão de Feature
${admin_workflow_status}    Em Triagem UI
${admin_workflow_key}       EM_TRIAGEM_UI
${admin_workflow_from}      BACKLOG
${admin_people_search}      robot.qa
# #110: a persona que tem as sessões encerradas pela tela
${admin_incident_search}    robot.bo
