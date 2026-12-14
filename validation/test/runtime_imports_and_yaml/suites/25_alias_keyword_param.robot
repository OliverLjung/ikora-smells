*** Settings ***

*** Test Cases ***
25_alias_keyword_param
    Load Tool As    Tool
    ${result}    Run Keyword    Tool.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
Load Tool As
    [Arguments]    ${alias}
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
