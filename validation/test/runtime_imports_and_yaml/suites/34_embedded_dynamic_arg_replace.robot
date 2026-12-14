*** Settings ***
Resource    ../shared/nested/actions.resource
*** Test Cases ***
34_embedded_dynamic_arg_replace
    ${type}    Set Variable    System
    ${arg}    Set Variable    BAR
    Run Keyword    Check ${type} Something ${{$arg.replace("BAR", "foo")}}
*** Keywords ***
tools/do_thing
    No Operation
