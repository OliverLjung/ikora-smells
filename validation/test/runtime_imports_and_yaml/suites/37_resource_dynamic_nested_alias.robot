*** Settings ***

*** Test Cases ***
37_resource_dynamic_nested_alias
    ${path}    Set Variable    ${CURDIR}/../shared/nested/actions.resource
    Import Resource    ${path}
    ${name}    Set Variable    actions.Resource Action
    Run Keyword    ${name}
*** Keywords ***
tools/do_thing
    No Operation
