*** Test Cases ***
continue_alias
    ${alias}    Run Keyword And Continue On Failure    Set Variable    AliasTool
    Import Library    ${CURDIR}/assets/Tool.py    AS    ${alias}
    ${v}    AliasTool.Launch Action
    Should Be Equal    ${v}    reached
