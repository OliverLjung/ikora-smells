*** Settings ***

*** Test Cases ***
28_alias_for
    FOR    ${alias}    IN    Tool
        Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    END
    ${result}    Run Keyword    Tool.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
