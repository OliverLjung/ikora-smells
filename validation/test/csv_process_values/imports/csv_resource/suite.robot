*** Test Cases ***
csv_resource
    ${name}    Evaluate    next(__import__("csv").reader(["marker.resource"]))[0]
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
