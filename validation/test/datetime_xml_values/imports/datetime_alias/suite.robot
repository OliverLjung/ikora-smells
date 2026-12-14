*** Settings ***
Library    DateTime

*** Test Cases ***
datetime_alias
    ${year}    Convert Date    2024-01-02    result_format=%Y
    Import Library    ${CURDIR}/assets/Tool.py    AS    Year${year}
    ${v}    Year2024.Launch Action
    Should Be Equal    ${v}    reached
