*** Settings ***

*** Test Cases ***
50_runtime_import_alias_inline_expression
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${{"To" + "ol"}}
    ${result}    Run Keyword    Tool.Perform Task
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
