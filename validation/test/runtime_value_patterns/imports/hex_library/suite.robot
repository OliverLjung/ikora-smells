*** Settings ***
Library    Collections
Library    String

*** Test Cases ***
hex_library
    ${name}    Evaluate    bytes.fromhex("546f6f6c2e7079").decode()
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
