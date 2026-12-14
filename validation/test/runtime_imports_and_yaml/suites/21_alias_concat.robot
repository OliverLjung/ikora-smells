*** Settings ***

*** Test Cases ***
21_alias_concat
    ${alias}    Catenate    SEPARATOR=    To    ol
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    ${result}    Run Keyword    ${alias}.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
