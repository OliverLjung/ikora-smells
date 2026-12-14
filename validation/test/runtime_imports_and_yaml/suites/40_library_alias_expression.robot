*** Settings ***

*** Test Cases ***
40_library_alias_expression
    ${alias}    Evaluate    "TOOL".lower().title()
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    ${result}    Run Keyword    ${alias}.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
