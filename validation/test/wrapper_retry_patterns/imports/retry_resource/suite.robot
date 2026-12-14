*** Test Cases ***
retry_resource
    ${name}    Wait Until Keyword Succeeds    1x    0s    Set Variable    marker.resource
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
