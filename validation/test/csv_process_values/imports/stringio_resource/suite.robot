*** Test Cases ***
stringio_resource
    ${name}    Evaluate    __import__("io").StringIO("marker.resource").read()
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
