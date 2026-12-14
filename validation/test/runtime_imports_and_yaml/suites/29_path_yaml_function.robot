*** Settings ***
Resource    ../shared/nested/relay.resource
*** Test Cases ***
29_path_yaml_function
    ${script}    Evaluate    $script_name.upper().lower()
    Run Keyword    ${WORKDIR}/${script}
*** Keywords ***
tools/do_thing
    No Operation
