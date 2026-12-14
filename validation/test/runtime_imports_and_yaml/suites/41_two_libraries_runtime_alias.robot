*** Settings ***

*** Test Cases ***
41_two_libraries_runtime_alias
    ${one}    Set Variable    Tool
    ${two}    Set Variable    Other
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${one}
    Import Library    ${CURDIR}/../shared/nested/alternate.py    AS    ${two}
    ${result}    Run Keyword    ${one}.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
