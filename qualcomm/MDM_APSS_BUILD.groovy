/* Parameters*/
def clobber = params.CLOBBER
def repository = params.REPOSITORY
def repository_device = params.REPOSITORY_DEVICE
String cas_branch = params.CAS_BRANCH
String distro = (params.DISTRO) ? params.DISTRO : ''
String goal = (params.GOAL) ? params.GOAL : ''
String imx8_branch = (params.IMX8_BRANCH) ? params.IMX8_BRANCH : ''
String machine = (params.MACHINE) ? params.MACHINE : ''
String target = params.TARGET ? params.TARGET : ''
String verbose = params.VERBOSE == "yes"? "-x": ""

/* Environemnt */
String job_base_name = env.JOB_BASE_NAME

/* Defaults */
def checkout_to
def parsing_rule
def timeout_minutes = 60
def workspace

/* nodes */
def build_node_map =
[
    'mdm9615-le-5-5-1_amss_oem':          'mdm && build && dsu12',
    'mdm9650-le-2-3_amss_standard_oem':   'mdm && build && dsu14',
    'sa415m-le-1-7_test_device':          'mdm && build && dsu16',
    'sa415m-le-1-7_amss_standard_oem_imx':'nxp',
    'sa515m-le-2-0_test_device':          'mdm && build && dsu16',
    'sa515m-le-2-0_amss_standard_oem_eap':'nxp',
    'sa515m-le-2-1_test_device':          'mdm && build && dsu16',
    'sa515m-le-2-1_amss_standard_oem_eap':'nxp',
]

def build_node = 'mdm && build && dsu14'
if(build_node_map.containsKey(repository))
{
    echo "INFO: overwriting default build node"
    build_node = build_node_map[repository]
}


/* Git */
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

/* Git CM */
def cm_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def cm_remote = 'buic-scm:p1/project/common/telematics-cm'
def remote = "buic-scm:p1/package/qualcomm/${repository}"


/* Execution calculated */
def build_tag = 'N/A'
String build_id = 'N/A'
def buid_properties_file = 'BUILDID.properties'

/* Static */
Boolean is_eap = (repository =~ 'imx$')||(repository =~ 'eap$')
String suffix = is_eap ? 'eap': 'apss'


if (cas_branch != "master" && clobber != 'true') {
    echo "WARNING: non-mainline branches require a cleanup!"
    // clobber="true"
}


def env_list = [
/* From environment */
    "BUILD_LOG_URL=${env.BUILD_URL}",
    "BUILD_NUMBER=${env.BUILD_NUMBER}",
    "JENKINS_HOME=${env.JENKINS_HOME}",
    "JOB_BASE_NAME=${env.JOB_BASE_NAME}",
    "JOB_NAME=${env.JOB_NAME}",
/* From build parameters */
    "IMX8_MANIFEST=${env.IMX8_MANIFEST}",
]

/* Start execution */
node(build_node){
    workspace = util.get_workspace()
    checkout_to = "${workspace}/.launchers"
    parsing_rule = "${checkout_to}/config/parsing/apss"
    timestamps {
        stage('Bootstrap'){
            checkout([$class: 'GitSCM', branches: [[name: "${cas_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'CloneOption', noTags: false, reference: '', shallow: true, timeout: timeout_minutes], [$class: 'CheckoutOption', timeout: timeout_minutes]]])
            checkout([$class: 'GitSCM', branches: [[name: "${cm_branch}" ]], userRemoteConfigs: [[url: "${cm_remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"]]])

            /* Record the git tag */
            sh('git describe > BUILD_DESCRIPTION.properties')
            build_tag = readFile('BUILD_DESCRIPTION.properties').trim()
        } /* bootstrap */

        try {

            /*
             *
             */
            stage('Build'){
                withEnv(env_list){
                    extra_args = is_eap ? "${imx8_branch} ${machine} ${goal} ${distro}" : "${target}"
                    sh("bash ${verbose} ${checkout_to}/linux/qualcomm/build_${suffix}.sh ${workspace} ${clobber} ${repository} ${extra_args}")
                }
                build_id = readFile(buid_properties_file).trim().tokenize('=').getAt(1)
                // Remove endline which causes joins to fail
            } /* build */

            /*
             * Add the images to Jenkins
             */
            if (fileExists('common/build')){
                stage('Archive'){
                    archiveArtifacts artifacts: "common/build/**", onlyIfSuccessful: true
                } /* stage */
            } /* fileExists */

            /*
             * Repositories containning 'test_device' on it already contain the
             * pre-build binaries on it. There's no need to merge amsss + test
             */
            if(repository_device)
            {
                /*
                *  Copies Qualcomm binaries plus the compiled artifacts
                */
                stage('Stage')
                {
                    String remote_device = "buic-scm:p1/package/qualcomm/${repository_device}"
                    dir('staging')
                    {
                       checkout([
                            $class: 'GitSCM',
                            branches: [[name: "${cas_branch}"]],
                            userRemoteConfigs: [[url: "${remote_device}"], [credentialsId: "${credentials}"]],
                            extensions:
                            [
                                [$class: 'CloneOption', noTags: false, reference: '', shallow: true, timeout: timeout_minutes],
                                [$class: 'CheckoutOption', timeout: timeout_minutes]
                            ]
                        ])
                       sh("bash ${verbose} ${checkout_to}/linux/qualcomm/stage_${suffix}.sh ${build_tag} ${build_id} ${job_base_name}")
                   } /* dir */
                } /* stage */
            } else {
                if(!is_eap)
                {
                    /*
                     *  Queries the partition layout for its filename components and copies into a sigle location
                     *  to be uploaded to a shared drive.
                     */
                    stage('Flatten')
                    {
                        sh("bash ${verbose} ${checkout_to}/linux/qualcomm/flat_build.sh ${build_id} ${job_base_name}")
                    } /* Flatten */
                } /* non-eap */
            } /* repository_device || suffix */

            /*
             *  Pushes tags
             *  Copies kernel-build-artifacts
             */
            stage('Publish')
            {
                sh("bash ${verbose} ${checkout_to}/linux/qualcomm/sync.sh ${repository} ${build_tag} ${build_id} ${job_base_name}")
            } /* publish */

            /*
             * Copies the images to the release shared drive
             */
            stage('Promote')
            {
                sh("bash ${verbose} ${checkout_to}/linux/qualcomm/promote.sh ${repository} ${build_tag} ${build_id} ${job_base_name}")
            } /* promote */
        } /* try */
        catch (err) {
            echo err.toString()
            currentBuild.result = 'FAILURE'
        } /* catch */
        finally {
            currentBuild.description = "${build_tag} - ${build_id}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: true, useProjectRule: true])

            /* Free space from the node */
            if("${params.CLEANUP}" == 'true') {
                deleteDir()
            } /* CLEANUP */
        } /* finally */
    } /* timestamps */
}
/* End execution */
