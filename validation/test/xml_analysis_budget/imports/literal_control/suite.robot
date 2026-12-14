*** Test Cases ***
Literal Resource Import
    Import Resource    ${CURDIR}/assets/marker.resource
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
Literal Library Alias
    Import Library    ${CURDIR}/assets/Tool.py    AS    AliasTool
    ${v}    AliasTool.Launch Action
    Should Be Equal    ${v}    reached
