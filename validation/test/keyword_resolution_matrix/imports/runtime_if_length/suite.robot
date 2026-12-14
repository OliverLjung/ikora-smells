*** Settings ***

*** Test Cases ***
Import runtime_if_length
    IF    len([1]) == 1
        Import Resource    marker.resource
    END
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
