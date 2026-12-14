*** Test Cases ***
continue_resource
    ${name}    Run Keyword And Continue On Failure    Set Variable    marker.resource
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
