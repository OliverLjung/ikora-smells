*** Test Cases ***
statistics_resource
    ${i}    Evaluate    int(__import__("statistics").mean([0,2]))
    @{names}    Create List    missing.resource    marker.resource
    Import Resource    ${CURDIR}/assets/${names}[${i}]
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
