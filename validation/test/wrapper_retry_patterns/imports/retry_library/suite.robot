*** Test Cases ***
retry_library
    ${name}    Wait Until Keyword Succeeds    1x    0s    Set Variable    Tool.py
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
