*** Settings ***

*** Test Cases ***
42_runtime_alias_wrapped
    ${alias}    Set Variable    Tool
    Run Keyword    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    ${result}    Run Keyword    ${alias}.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
