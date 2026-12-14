*** Settings ***
Library    Collections
Library    String

*** Test Cases ***
dict_method_resource
    &{values}    Create Dictionary
    ${name}    Call Method    ${values}    setdefault    resource    marker.resource
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
