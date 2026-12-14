*** Settings ***
Resource    ../shared/nested/actions.resource
*** Test Cases ***
48_keyword_method_keyword_name_default
    Use Embedded Default
*** Keywords ***
tools/do_thing
    No Operation
Use Embedded
    [Arguments]    ${arg}
    Run Keyword    Check System Something ${{$arg.lower() + "_foo"}}
Use Embedded Default
    [Arguments]    ${arg}=ABC
    Run Keyword    Check System Something ${{$arg.lower() + "_foo"}}
