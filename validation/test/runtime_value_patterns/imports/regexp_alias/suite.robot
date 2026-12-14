*** Settings ***
Library    Collections
Library    String

*** Test Cases ***
regexp_alias
    ${alias}    Evaluate    __import__("re").match("(Alias)(Tool)", "AliasTool").expand(r"\\1\\2")
    Import Library    ${CURDIR}/assets/Tool.py    AS    ${alias}
    ${v}    AliasTool.Launch Action
    Should Be Equal    ${v}    reached
