*** Settings ***
Resource    ../shared/nested/relay.resource
*** Test Cases ***
46_runtime_import_yaml_derived_path
    ${name}    Evaluate    $script_name.upper().lower()
    Run Keyword    ${WORKDIR}/${name}
*** Keywords ***
tools/do_thing
    No Operation
