*** Settings ***
Library    Collections
Library    String

*** Test Cases ***
deque_resource
    ${name}    Evaluate    __import__("collections").deque(["marker.resource"]).pop()
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
