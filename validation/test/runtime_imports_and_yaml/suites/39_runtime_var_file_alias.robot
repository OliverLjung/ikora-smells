*** Settings ***

*** Test Cases ***
39_runtime_var_file_alias
    Import Variables    ${CURDIR}/../shared/nested/values.yaml
    ${alias}    Set Variable    ${ns}
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${alias}
    ${result}    Run Keyword    ${alias}.${kw}
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
