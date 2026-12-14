*** Settings ***
Resource    ../shared/nested/relay.resource
*** Test Cases ***
30_path_yaml_method
    ${script}    Set Variable    ${script_name.upper().lower()}
    Run Keyword    ${WORKDIR}/${script}
*** Keywords ***
tools/do_thing
    No Operation
