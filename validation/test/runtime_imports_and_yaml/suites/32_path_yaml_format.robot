*** Settings ***
Resource    ../shared/nested/relay.resource
*** Test Cases ***
32_path_yaml_format
    ${path}    Evaluate    "{}/{}".format($WORKDIR, $script_name)
    Run Keyword    ${path}
*** Keywords ***
tools/do_thing
    No Operation
