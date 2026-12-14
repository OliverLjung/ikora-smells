*** Settings ***

*** Test Cases ***
38_runtime_var_yaml_then_import
    Import Variables    ${CURDIR}/../shared/nested/values.yaml
    Import Library    ${CURDIR}/../shared/nested/tool.py    AS    ${ns}
    ${result}    Run Keyword    ${ns}.${kw}
    Should Be Equal    ${result}    done
*** Keywords ***
tools/do_thing
    No Operation
