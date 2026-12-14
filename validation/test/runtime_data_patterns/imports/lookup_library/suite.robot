*** Settings ***
Library    OperatingSystem
Library    String

*** Test Cases ***
lookup_library
    ${text}    Get File    ${CURDIR}/library.txt
    ${name}    Strip String    ${text}
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
