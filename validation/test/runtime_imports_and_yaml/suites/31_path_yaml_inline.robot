*** Settings ***
Resource    ../shared/nested/relay.resource
*** Test Cases ***
31_path_yaml_inline
    Run Keyword    ${{$WORKDIR + "/" + $script_name}}
*** Keywords ***
tools/do_thing
    No Operation
