*** Test Cases ***
ignore_resource
    ${status}    ${name}    Run Keyword And Ignore Error    Set Variable    marker.resource
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
