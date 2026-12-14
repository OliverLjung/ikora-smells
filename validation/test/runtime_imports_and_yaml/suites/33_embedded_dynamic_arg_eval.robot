*** Settings ***
Resource    ../shared/nested/actions.resource
*** Test Cases ***
33_embedded_dynamic_arg_eval
    ${type}    Set Variable    System
    ${arg}    Set Variable    BAR
    ${value}    Evaluate    $arg.lower() + "_foo"
    Run Keyword    Check ${type} Something ${value}
*** Keywords ***
tools/do_thing
    No Operation
