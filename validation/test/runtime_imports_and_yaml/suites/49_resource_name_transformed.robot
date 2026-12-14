*** Settings ***

*** Test Cases ***
49_resource_name_transformed
    ${path}    Evaluate    "ACTIONS.RESOURCE".lower()
    Import Resource    ${CURDIR}/../shared/nested/${path}
    Run Keyword    actions.Resource Action
*** Keywords ***
tools/do_thing
    No Operation
