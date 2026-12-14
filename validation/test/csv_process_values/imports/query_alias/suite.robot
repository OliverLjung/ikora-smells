*** Test Cases ***
query_alias
    ${alias}    Evaluate    __import__("urllib.parse", fromlist=["parse_qs"]).parse_qs("alias=AliasTool")["alias"][0]
    Import Library    ${CURDIR}/assets/Tool.py    AS    ${alias}
    ${v}    AliasTool.Launch Action
    Should Be Equal    ${v}    reached
