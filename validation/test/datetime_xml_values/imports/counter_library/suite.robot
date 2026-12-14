*** Settings ***
Library    DateTime

*** Test Cases ***
counter_library
    ${name}    Evaluate    __import__("collections").Counter(["Tool.py"]).most_common(1)[0][0]
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
