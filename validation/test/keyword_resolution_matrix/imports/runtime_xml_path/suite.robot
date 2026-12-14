*** Settings ***
Library    XML
*** Test Cases ***
Import runtime_xml_path
    ${node}=    Parse XML    <path>marker.resource</path>
    ${path}=    Get Element Text    ${node}
    Import Resource    ${path}
    ${value}=    Resource Marker
    Should Be Equal    ${value}    imported
