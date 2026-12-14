*** Settings ***

*** Test Cases ***
15_runtime_alias_from_variable
    ${alias}    Set Variable    Tool
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    ${result}    Run Keyword    ${alias}.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
target Exists
    No Operation
