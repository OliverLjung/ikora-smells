*** Settings ***
Library    OperatingSystem

*** Test Cases ***
Import Path Join
    ${file}    Join Path    ${CURDIR}    assets    marker.resource
    Import Resource    ${file}
    ${value}    Resource Marker
    Should Be Equal    ${value}    imported
