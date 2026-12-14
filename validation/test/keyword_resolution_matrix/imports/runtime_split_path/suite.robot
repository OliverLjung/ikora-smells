*** Settings ***
Library    String
*** Test Cases ***
Import runtime_split_path
    @{pieces}=    Split String From Right    x:marker.resource    :    1
    Import Resource    ${pieces}[1]
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
