*** Settings ***
Library    String
*** Test Cases ***
String library path import
    ${path}    Convert To Lower Case    RESOURCE WITH SPACE.RESOURCE
    Import Resource    ${CURDIR}/nested/${path}
    Resource Target
