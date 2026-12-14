*** Settings ***
Resource    ../shared/nested/actions.resource
*** Test Cases ***
11_expression_arg_on_embedded
    ${type}    Set Variable    System
    ${arg}    Set Variable    BAR
    Run Keyword    Check ${type} Something ${{$arg.lower() + "_foo"}}
*** Keywords ***
tools/do_thing
    No Operation
target Exists
    No Operation
