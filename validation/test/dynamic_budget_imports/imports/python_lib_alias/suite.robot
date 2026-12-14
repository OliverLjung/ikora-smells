*** Settings ***
Library    feeder.py

*** Test Cases ***
python_lib_alias
    ${alias}    Get Library Alias
    Import Library    ${CURDIR}/assets/Tool.py    AS    ${alias}
    ${v}    AliasTool.Launch Action
    Should Be Equal    ${v}    reached
