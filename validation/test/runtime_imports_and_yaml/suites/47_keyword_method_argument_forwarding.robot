*** Settings ***
Resource    ../shared/nested/actions.resource
*** Test Cases ***
47_keyword_method_argument_forwarding
    ${arg}    Set Variable    ABC
    Use Embedded    ${arg}
*** Keywords ***
tools/do_thing
    No Operation
Use Embedded
    [Arguments]    ${arg}
    Run Keyword    Check System Something ${{$arg.lower() + "_foo"}}
Use Embedded Default
    [Arguments]    ${arg}=ABC
    Run Keyword    Check System Something ${{$arg.lower() + "_foo"}}
