*** Settings ***

*** Test Cases ***
27_alias_if
    ${alias}    Set Variable    Tool
    IF    True
        Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    END
    ${result}    Run Keyword    ${alias}.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
